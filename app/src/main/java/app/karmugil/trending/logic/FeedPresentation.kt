package app.karmugil.trending.logic

/**
 * Pure presentation logic for the feed screen: badge selection, view summary pill,
 * mute suggestions, read progress, and zero-DB collapsed movers preview.
 *
 * Pure JVM (no Android, Compose, or JNI) so unit tests exercise every rule directly.
 */

enum class BadgeKind {
    STACK_AFFECTED,
    SECURITY,
    BREAKOUT,
    CROSS_SOURCE,
    RISING,
    NEW_AND_TRENDING,
    INTEREST,
    SPIKE_SOURCE,
    SPAM,
}

data class StoryBadge(
    val kind: BadgeKind,
    val label: String,
    val critical: Boolean = false,
    val accented: Boolean = false,
)

/**
 * Choose badges to show on a story card.
 *
 * Compact cards show at most 1 badge from the core priority order:
 * stack affected -> security -> breakout -> HN + GitHub -> rising.
 *
 * Comfortable cards show at most 2 badges, using the same top-5 priority first
 * and filling remaining slots from secondary tags (New & Trending, interest,
 * Spikes source, spam).
 */
fun storyBadges(
    story: Story,
    compact: Boolean,
    spikeSourceLabel: String? = null,
    maxCount: Int = if (compact) 1 else 2,
): List<StoryBadge> {
    if (maxCount <= 0) return emptyList()
    val out = ArrayList<StoryBadge>(maxCount)

    fun addIfSpace(badge: StoryBadge): Boolean {
        if (out.size >= maxCount) return false
        out.add(badge)
        return true
    }

    val stackAffected = story.affectsStack.isNotEmpty() || story.has(Flags.STACK_AFFECTED)
    if (stackAffected) {
        val dep = story.affectsStack.trim()
        val label = if (dep.isNotEmpty()) "Stack: $dep" else "In your stack"
        addIfSpace(StoryBadge(BadgeKind.STACK_AFFECTED, label, critical = true))
    }

    if (story.has(Flags.SECURITY)) {
        val label = story.tag.trim().ifEmpty { "Security" }.replaceFirstChar { it.uppercase() }
        addIfSpace(StoryBadge(BadgeKind.SECURITY, label, critical = true))
    }

    if (story.has(Flags.BREAKOUT)) {
        addIfSpace(StoryBadge(BadgeKind.BREAKOUT, "Breakout", accented = true))
    }

    if (story.crossSource || story.has(Flags.CROSS_SOURCE)) {
        addIfSpace(StoryBadge(BadgeKind.CROSS_SOURCE, "HN + GitHub"))
    }

    if (story.has(Flags.RISING)) {
        addIfSpace(StoryBadge(BadgeKind.RISING, "Rising", accented = true))
    }

    if (compact || out.size >= maxCount) return out

    if (story.has(Flags.NEW_AND_TRENDING)) {
        addIfSpace(StoryBadge(BadgeKind.NEW_AND_TRENDING, "New & Trending"))
    }

    if (story.has(Flags.INTEREST) && story.matched.isNotBlank()) {
        addIfSpace(StoryBadge(BadgeKind.INTEREST, story.matched.trim()))
    }

    if (!spikeSourceLabel.isNullOrBlank()) {
        addIfSpace(StoryBadge(BadgeKind.SPIKE_SOURCE, spikeSourceLabel))
    }

    if (story.has(Flags.SPAM)) {
        addIfSpace(StoryBadge(BadgeKind.SPAM, "Likely spam"))
    }

    return out
}

/** True when a story carries a critical signal (stack affected or security). */
fun isCriticalStory(story: Story): Boolean =
    story.affectsStack.isNotEmpty() || story.has(Flags.STACK_AFFECTED) || story.has(Flags.SECURITY)

/** Origin label for a merged Spikes story, or null outside Spikes. */
fun spikeSourceLabelFor(story: Story, spikes: Boolean): String? = when {
    !spikes -> null
    story.id.startsWith("gh:trending:") -> "Trending"
    story.id.startsWith("gh:") -> "New"
    else -> "HN"
}

/** Summary pill text and active filter badge count shown beside the feed tabs. */
data class FeedSummary(
    val text: String,
    val activeFilterCount: Int,
)

fun feedSummary(
    feedId: FeedId,
    hours: Int,
    mode: Mode,
    filter: Filter,
    topic: String,
    lang: String,
    spikesCreatedWithin: Int = 24,
    spikesView: SpikesView = SpikesView.STORIES,
    ghSource: GitHubSourceFilter = GitHubSourceFilter.ALL,
    ghSort: GitHubSort = GitHubSort.RANKED,
    ghMinForks: Int = 0,
): FeedSummary {
    if (feedId.isWorld) return FeedSummary(text = "", activeFilterCount = 0)

    val activeCount = activeFilterCount(
        feedId = feedId,
        mode = mode,
        filter = filter,
        topic = topic,
        lang = lang,
        spikesView = spikesView,
        ghSource = ghSource,
        ghSort = ghSort,
        ghMinForks = ghMinForks,
    )

    val text = when (feedId) {
        FeedId.WORLD -> ""
        FeedId.GITHUB -> {
            val period = periodShortLabel(hours)
            if (ghSource != GitHubSourceFilter.ALL) "$period · ${ghSource.label}" else period
        }
        FeedId.HN -> if (mode == Mode.SPIKES) {
            val base = "≤${spikesCreatedWithin}h"
            if (spikesView == SpikesView.WORDS) "$base · Words" else "$base · Spikes"
        } else {
            "${hours}h · ${modeShortLabel(mode)}"
        }
    }

    return FeedSummary(text = text, activeFilterCount = activeCount)
}

fun activeFilterCount(
    feedId: FeedId,
    mode: Mode = Mode.HOT,
    filter: Filter,
    topic: String,
    lang: String,
    spikesView: SpikesView = SpikesView.STORIES,
    ghSource: GitHubSourceFilter = GitHubSourceFilter.ALL,
    ghSort: GitHubSort = GitHubSort.RANKED,
    ghMinForks: Int = 0,
): Int {
    if (feedId.isWorld) return 0
    var count = 0
    if (filter != Filter.ALL) count++
    if (topic.isNotBlank()) count++
    if (feedId.isGithub) {
        if (lang.isNotBlank()) count++
        if (ghSource != GitHubSourceFilter.ALL) count++
        if (ghSort != GitHubSort.RANKED) count++
        if (ghMinForks > 0) count++
    }
    if (feedId.isHn && mode == Mode.SPIKES && spikesView != SpikesView.STORIES) {
        count++
    }
    return count
}

fun canResetFilters(
    feedId: FeedId,
    hours: Int,
    mode: Mode = Mode.HOT,
    filter: Filter,
    topic: String,
    lang: String,
    spikesCreatedWithin: Int = 24,
    spikesView: SpikesView = SpikesView.STORIES,
    ghSource: GitHubSourceFilter = GitHubSourceFilter.ALL,
    ghSort: GitHubSort = GitHubSort.RANKED,
    ghMinForks: Int = 0,
): Boolean {
    if (feedId.isWorld) return false
    if (activeFilterCount(feedId, mode, filter, topic, lang, spikesView, ghSource, ghSort, ghMinForks) > 0) return true
    if (feedId.isHn && mode == Mode.SPIKES && spikesCreatedWithin != 24) return true
    return false
}

private fun periodShortLabel(hours: Int): String = when (hours) {
    24 -> "Month"
    6 -> "Week"
    else -> "Today"
}

private fun modeShortLabel(mode: Mode): String = when (mode) {
    Mode.HOT -> "Top"
    Mode.RISING -> "Rising"
    Mode.NEW -> "New"
    Mode.SPIKES -> "Spikes"
}

private val UNMUTABLE_SITES = setOf(
    "github.com",
    "news.ycombinator.com",
)

/** Suggestions for the long-press story sheet's mute actions. */
data class MuteSuggestions(
    val site: String?,
    val topic: String?,
)

/**
 * Derive safe "Mute <site>" and "Mute <topic>" candidates for [story].
 *
 * Never suggests muting `github.com`, `news.ycombinator.com`, or an empty site.
 * Topic comes from [interestKeywordFor] and is omitted if identical to the site.
 */
fun muteSuggestionsFor(story: Story): MuteSuggestions {
    val rawSite = story.domain.trim().ifEmpty {
        if (story.id.startsWith("gh:")) "" else extractUrlHost(story.url)
    }
    val site = normalizeMute(rawSite)
        ?.takeIf { '.' in it && ' ' !in it && it !in UNMUTABLE_SITES }

    val rawTopic = interestKeywordFor(story)?.trim()?.takeIf { it.isNotEmpty() }
    val topic = rawTopic?.takeUnless { site != null && it.equals(site, ignoreCase = true) }

    return MuteSuggestions(site = site, topic = topic)
}

private fun extractUrlHost(url: String): String {
    val trimmed = url.trim()
    if ("://" !in trimmed) return ""
    var authority = trimmed.substringAfter("://")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
    if ('@' in authority) authority = authority.substringAfterLast('@')
    return authority.substringBefore(':')
}

/** Catch-up progress counts for the currently displayed stories. */
data class ReadProgress(
    val read: Int,
    val shown: Int,
)

fun readProgress(
    shown: List<Story>,
    seen: Set<String>,
    aliasById: Map<String, Set<String>> = emptyMap(),
): ReadProgress {
    if (shown.isEmpty()) return ReadProgress(read = 0, shown = 0)
    val uniqueIds = HashSet<String>(shown.size)
    var read = 0
    for (story in shown) {
        if (uniqueIds.add(story.id) && isRepoRead(story, seen, aliasById[story.id].orEmpty())) {
            read++
        }
    }
    return ReadProgress(read = read, shown = uniqueIds.size)
}

/** Single-line summary for the collapsed Movers header, built without touching SnapshotStore. */
data class MoversPreview(
    val title: String,
    val delta: Double,
)

/**
 * Compute the top real mover from in-memory [Story] data using the same shared
 * [buildRealMovers] logic as the expanded chart (no DB reads while collapsed).
 * Returns null when no story has a real gain worth showing, so Movers hides.
 */
fun collapsedMoversPreview(
    stories: List<Story>,
    mode: Mode,
    nowSec: Long,
    windowSec: Long,
    minGain: Double = MIN_REAL_MOVER_GAIN,
): MoversPreview? {
    if (stories.isEmpty() || windowSec <= 0L) return null
    val chart = buildRealMovers(
        stories = stories,
        samplesById = emptyMap(),
        nowSec = nowSec,
        windowSec = windowSec,
        plotLimit = 1,
        deltaMode = true,
        minGain = minGain,
        mode = mode,
    )
    val top = chart.series.firstOrNull() ?: return null
    val cleanTitle = top.title.trim()
    if (cleanTitle.isEmpty()) return null
    return MoversPreview(title = cleanTitle, delta = top.delta)
}

/** Allow 3 title lines on compact cards at large font scales (1.3x and up). */
fun cardTitleMaxLines(fontScale: Float): Int = if (fontScale >= 1.3f) 3 else 2

/** Pure JVM compact number formatter matching core's `fmt_compact`. */
fun formatCompactCount(n: Double): String {
    if (!n.isFinite()) return "0"
    val neg = n < 0.0
    val v = kotlin.math.abs(n)
    val scales = arrayOf(
        1_000_000_000_000.0 to "T",
        1_000_000_000.0 to "B",
        1_000_000.0 to "M",
        1_000.0 to "k",
    )
    for ((div, suffix) in scales) {
        if (v >= div) {
            val scaled = v / div
            val text = if (scaled < 10.0) {
                val rounded = kotlin.math.round(scaled * 10.0) / 10.0
                if (rounded >= 10.0) {
                    kotlin.math.round(rounded).toLong().toString()
                } else {
                    val tenths = kotlin.math.round(rounded * 10.0).toLong()
                    if (tenths % 10L == 0L) (tenths / 10L).toString() else "${tenths / 10L}.${tenths % 10L}"
                }
            } else {
                kotlin.math.round(scaled).toLong().toString()
            }
            return if (neg) "-$text$suffix" else "$text$suffix"
        }
    }
    val whole = kotlin.math.round(v).toLong()
    return if (neg && whole != 0L) "-$whole" else whole.toString()
}

/** Format compact point count with proper singular/plural ("1 pt" vs "42 pts"). */
fun formatPoints(score: Double): String {
    val text = formatCompactCount(score)
    return if (text == "1") "1 pt" else "$text pts"
}

/** Format full-word point count ("1 point" vs "42 points"). */
fun formatPointsLong(score: Double): String {
    val text = formatCompactCount(score)
    return if (text == "1") "1 point" else "$text points"
}

/** Format star count with proper singular/plural ("1 star" vs "42 stars"). */
fun formatStars(score: Double): String {
    val text = formatCompactCount(score)
    return if (text == "1") "1 star" else "$text stars"
}

/** Format fork count with proper singular/plural ("1 fork" vs "42 forks"). */
fun formatForks(forks: Double): String {
    val text = formatCompactCount(forks)
    return if (text == "1") "1 fork" else "$text forks"
}

/** Clean single-line repository description for repo cards (strips appended Trendshift tag lines). */
fun repoDescriptionLine(story: Story): String =
    story.blurb.substringBefore('\n').trim()

/** True when [Story.extra] holds an explicit period star gain (Shift or legacy GH Trending HTML). */
fun hasPeriodStarGain(story: Story): Boolean =
    story.id.startsWith("gh:trending:") || story.id.startsWith("ts:")

/**
 * Plain-language offline / HTTP error message shared across every feed source
 * (Hacker News, GitHub, Trendshift, Wikipedia). Never leaks raw socket or DNS strings.
 */
fun plainTroubleMessage(
    sourceName: String,
    httpCode: Int?,
    retryAfterSec: Long? = null,
): String {
    val limited = httpCode == 429 || (httpCode == 403 && sourceName == "GitHub")
    val base = when {
        httpCode == null -> "Couldn't reach $sourceName. Check your connection."
        limited -> "$sourceName is limiting requests. Try again in a minute."
        httpCode in 500..599 -> "$sourceName is having trouble right now (error $httpCode)."
        else -> "$sourceName turned down the request (error $httpCode)."
    }
    if (retryAfterSec != null && retryAfterSec in 1L..3600L) {
        if (limited && "in a minute" in base) {
            val whenText = if (retryAfterSec < 90L) "$retryAfterSec seconds" else "${(retryAfterSec + 59L) / 60L} minutes"
            return base.replace("in a minute", "in $whenText")
        }
        if ("Try again" !in base) return "$base Try again in ${retryAfterSec}s."
    }
    return base
}
