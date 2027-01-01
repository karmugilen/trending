package app.karmugil.trending.logic

/**
 * Pure merge, deduplication, unit-honest ranking, and cross-source read/saved
 * matching for the unified GitHub tab (Trending + Trendshift + New repos).
 *
 * Pure JVM (no Android/Compose/JNI); unit-tested in `GitHubMergeTest`.
 */

/** Which upstream GitHub source(s) surfaced a repository. */
enum class GitHubSourceTag(val label: String) {
    TRENDING("Trending"),
    TRENDSHIFT("Trendshift"),
    NEW("New"),
}

/** Metadata attached to a merged GitHub repo card, keyed by [Story.id]. */
data class MergedRepoMeta(
    val canonicalKey: String,
    /** Ordered distinct sources that surfaced this repo (e.g. Trending, Trendshift). */
    val sources: List<GitHubSourceTag>,
    /** Every source Story.id merged into this card (for cross-source read/saved matching). */
    val aliasIds: Set<String>,
    /** Best 0-based rank across contributing sources. */
    val bestRank: Int,
    /** Explicit stars gained reported by Trendshift or legacy GH Trending, if available. */
    val starsGained: Double? = null,
    /** Period star-velocity / engagement unit only when from Trendshift. */
    val fromTrendshift: Boolean = false,
    /** Verified repository creation timestamp (unix seconds), or null when unknown / only push time exists. */
    val createdAtSec: Long? = null,
    /** True only when the repository was genuinely created within the active period. */
    val createdInPeriod: Boolean = false,
) {
    /** Full source names for StorySheet and TalkBack descriptions. */
    fun fullSourceLabel(): String = sources.joinToString(" · ") { it.label }

    /** Compact label for the card meta line ("Trending" or "3 sources"). */
    fun shortSourceLabel(): String = when (sources.size) {
        0 -> ""
        1 -> sources[0].label
        else -> "${sources.size} sources"
    }

    fun sourceBadgeText(): String = fullSourceLabel()
}

/** How a GitHub repo card's gain (and chart) was derived, best data first. */
enum class RepoGainSource {
    /** Tier 1: Real recorded snapshots on device (`story.spark`). */
    SNAPSHOTS,
    /** Tier 2: Period star gain reported by Trendshift or GitHub Trending. */
    REPORTED_PERIOD,
    /** Tier 3: Repo created within the active period (total stars = period gain). */
    CREATED_IN_PERIOD,
    /** Tier 4: Average (`stars / age * period`) from verified creation date, labelled "est.". */
    AVERAGE_FROM_AGE,
    /** Tier 5: No gain or creation date available -> faint placeholder "no history yet". */
    NONE,
}

/** Resolved gain and provenance for a GitHub repo card or overview row. */
data class RepoGain(
    val gain: Double?,
    val source: RepoGainSource,
) {
    val measured: Boolean get() = source == RepoGainSource.SNAPSHOTS
    val hasChart: Boolean get() = gain != null && gain.isFinite() && gain >= 1.0 && source != RepoGainSource.NONE
}

/** True when [story] represents a GitHub repository (Search, legacy Trending, or Trendshift). */
fun isGithubStory(story: Story): Boolean =
    story.id.startsWith("gh:") || story.id.startsWith("ts:")

/**
 * Total forks for a GitHub repo, or null when no source reported them.
 *
 * Search rows (`gh:<id>`) keep forks in [Story.extra]. Legacy HTML rows (`gh:trending:`)
 * keep period stars there and HN-sourced rows (`gh:hn:`) keep HN points, so neither counts.
 */
fun repoForks(story: Story): Double? {
    story.forks?.let { return it }
    if (!story.id.startsWith("gh:") || story.id.startsWith("gh:trending:") || story.id.startsWith("gh:hn:")) return null
    return story.extra.takeIf { it.isFinite() && it >= 0.0 }
}

/**
 * Verified creation timestamp to display as a repo's age, or null when only
 * push time (`pushed_at`) or fetch time is available.
 * Never shows bogus "3m"/"15m" push ages next to established repos.
 */
fun repoDisplayCreatedAt(
    story: Story,
    repoMeta: MergedRepoMeta? = null,
): Long? {
    if (!isGithubStory(story)) return story.t.takeIf { it > 0L }
    val fromMeta = repoMeta?.createdAtSec?.takeIf { it > 0L }
    if (fromMeta != null) return fromMeta
    if (story.createdAt > 0L) return story.createdAt
    // Standalone Trendshift stories carry repository_created_at in `t` (0L when absent).
    if (story.id.startsWith("ts:")) return story.t.takeIf { it > 0L }
    // Legacy/cached gh:* stories without `created_at` only have `pushed_at`, so hide age.
    return null
}

/**
 * Resolve a GitHub repo's gain in strict priority order (best data first):
 * 1. Recorded snapshots (`story.spark`, observed delta).
 * 2. Period gain reported by Trending or Trendshift for that owner/name.
 * 3. Repo created within [periodSec] -> total stars IS the period gain.
 * 4. Average (`stars / age * period`) when the real creation date is known (labelled "est.").
 * 5. None -> star total + faint "no history yet" placeholder.
 *
 * Total stars are NEVER labelled as a gain except in case 3 (created within the period).
 */
fun resolveRepoGain(
    story: Story,
    repoMeta: MergedRepoMeta? = null,
    nowSec: Long = 0L,
    periodSec: Long = 86_400L,
): RepoGain {
    // 1) Real recorded snapshots on the story (observed delta, never total stars).
    if (story.spark.size >= 2) {
        val pts = story.spark.filter { it.isFinite() && it >= 0.0 }
        if (pts.size >= 2) {
            val delta = pts.last() - pts.first()
            if (delta.isFinite() && delta >= 1.0) {
                return RepoGain(delta, RepoGainSource.SNAPSHOTS)
            }
        }
    }
    // 2) Explicit period star gain reported by Trendshift or legacy GH Trending.
    val metaGain = repoMeta?.starsGained
    if (metaGain != null && metaGain.isFinite() && metaGain >= 1.0) {
        return RepoGain(metaGain, RepoGainSource.REPORTED_PERIOD)
    }
    if (hasPeriodStarGain(story) && story.extra.isFinite() && story.extra >= 1.0) {
        return RepoGain(story.extra, RepoGainSource.REPORTED_PERIOD)
    }
    // 3) Created within the active period: total stars IS the period gain.
    val createdAt = repoDisplayCreatedAt(story, repoMeta)
    val inPeriod = (repoMeta?.createdInPeriod == true) ||
        (createdAt != null && nowSec > 0L && periodSec > 0L && (nowSec - createdAt) in 0L..periodSec)
    if (inPeriod && story.score.isFinite() && story.score >= 1.0) {
        return RepoGain(story.score, RepoGainSource.CREATED_IN_PERIOD)
    }
    // 4) Average (stars / age * period) only when the real creation date is known.
    if (createdAt != null && createdAt > 0L && nowSec > createdAt && periodSec > 0L &&
        story.score.isFinite() && story.score >= 1.0
    ) {
        val ageSec = (nowSec - createdAt).toDouble()
        val avg = story.score * (periodSec.toDouble() / ageSec)
        if (avg.isFinite() && avg >= 1.0) {
            return RepoGain(avg, RepoGainSource.AVERAGE_FROM_AGE)
        }
    }
    // 5) No known gain or creation date.
    return RepoGain(null, RepoGainSource.NONE)
}

/**
 * Honest known gain for a story/repo.
 * For GitHub repos, delegates to [resolveRepoGain] (never raw total stars unless created in period).
 */
fun knownRepoGain(
    story: Story,
    repoMeta: MergedRepoMeta? = null,
    nowSec: Long = 0L,
    periodSec: Long = 86_400L,
): Double? {
    if (!isGithubStory(story)) {
        val score = story.score
        return if (score.isFinite() && score >= 1.0) score else null
    }
    return resolveRepoGain(story, repoMeta, nowSec, periodSec).gain
}

/** Result of merging enabled GitHub sources into one deduplicated feed. */
data class MergedGitHubFeed(
    val feed: Feed,
    val metaById: Map<String, MergedRepoMeta>,
    /** Calm note when one or more sources failed while others loaded. */
    val partialFailureNote: String? = null,
    /** Unread merged repos newer than the session's last-visit timestamp. */
    val sinceLastLookCount: Int = 0,
)

/**
 * Extract case-insensitive `owner/name` canonical key for a GitHub repository.
 * Works across `gh:<id>`, `gh:trending:owner_repo`, and `ts:<h>:<id>`.
 */
fun canonicalRepoKey(story: Story): String? = canonicalRepoKey(story.url, story.title)

fun canonicalRepoKey(url: String, title: String): String? {
    val fromUrl = repoFromGithubUrl(url)
    if (fromUrl != null) return fromUrl
    val trimmed = title.trim().trim('/')
    val slash = trimmed.indexOf('/')
    if (slash > 0 && slash < trimmed.lastIndex && ' ' !in trimmed && '/' !in trimmed.substring(slash + 1)) {
        val owner = trimmed.substring(0, slash).trim().lowercase()
        val repo = trimmed.substring(slash + 1).trim().lowercase()
        if (owner.isNotEmpty() && repo.isNotEmpty()) return "$owner/$repo"
    }
    return null
}

private fun repoFromGithubUrl(url: String): String? {
    val trimmed = url.trim()
    if ("://" !in trimmed) return null
    val afterScheme = trimmed.substringAfter("://")
    val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.")
    if (host != "github.com") return null
    val path = afterScheme.substringAfter('/', "").substringBefore('?').substringBefore('#')
    val parts = path.split('/').filter { it.isNotEmpty() }
    if (parts.size < 2) return null
    val owner = parts[0].lowercase()
    val repo = parts[1].removeSuffix(".git").lowercase()
    if (owner.isEmpty() || repo.isEmpty()) return null
    return "$owner/$repo"
}

/** Canonical seen-mark token stored alongside raw Story.id so cross-source repos stay marked read. */
fun canonicalSeenToken(repoKey: String): String = "repo:${repoKey.lowercase()}"

/** True when [story] is read via its own id, any merged alias id, or canonical repo token. */
fun isRepoRead(
    story: Story,
    seen: Set<String>,
    aliasIds: Set<String> = emptySet(),
): Boolean {
    if (story.id in seen) return true
    for (alias in aliasIds) {
        if (alias in seen) return true
    }
    val key = canonicalRepoKey(story)
    return key != null && canonicalSeenToken(key) in seen
}

/** True when [story] is saved via its own id, any alias id, or matching canonical repo key. */
fun isRepoSaved(
    story: Story,
    savedIds: Set<String>,
    savedRepoKeys: Set<String>,
    aliasIds: Set<String> = emptySet(),
): Boolean {
    if (story.id in savedIds) return true
    for (alias in aliasIds) {
        if (alias in savedIds) return true
    }
    val key = canonicalRepoKey(story)
    return key != null && key in savedRepoKeys
}

/**
 * Merge Trending, Trendshift, and New Repos into one deduplicated feed.
 *
 * - Deduplicates on case-insensitive `owner/name`.
 * - Never adds or compares unlike units (stars gained vs Trendshift engagement vs forks).
 * - Ranks [GitHubSort.RANKED] by best 0-based rank position across sources, breaking ties
 *   by multi-source agreement (more sources first), then source order, then total stars.
 * - Preserves real snapshot `spark` arrays from GitHub slots when merged with Trendshift.
 * - Applies source filter, language filter, search query, Show filters (`For you`,
 *   `Unread`, `Since last looked`), mutes, and partial failure note.
 * - Drops repos under [minForks] forks; repos with an unknown fork count always stay.
 */
fun mergeGitHubFeeds(
    trending: Feed?,
    trendshift: Feed?,
    newRepos: Feed?,
    sourceFilter: GitHubSourceFilter = GitHubSourceFilter.ALL,
    sort: GitHubSort = GitHubSort.RANKED,
    lang: String = "",
    query: String = "",
    filter: Filter = Filter.ALL,
    seen: Set<String> = emptySet(),
    sinceLastLookSec: Long = 0L,
    muted: List<String> = emptyList(),
    minForks: Int = 0,
    failedSources: List<GitHubSourceTag> = emptyList(),
    nowSec: Long = 0L,
    periodSec: Long = 86_400L,
    limit: Int = 60,
): MergedGitHubFeed? {
    val activeTrending = if (sourceFilter == GitHubSourceFilter.ALL || sourceFilter == GitHubSourceFilter.TRENDING) trending else null
    val activeTrendshift = if (sourceFilter == GitHubSourceFilter.ALL || sourceFilter == GitHubSourceFilter.TRENDSHIFT) trendshift else null
    val activeNew = if (sourceFilter == GitHubSourceFilter.ALL || sourceFilter == GitHubSourceFilter.NEW) newRepos else null

    if (activeTrending == null && activeTrendshift == null && activeNew == null) {
        return null
    }

    data class Accumulator(
        val key: String,
        var primary: Story,
        val sources: LinkedHashSet<GitHubSourceTag> = LinkedHashSet(),
        val aliasIds: LinkedHashSet<String> = LinkedHashSet(),
        var bestRank: Int = Int.MAX_VALUE,
        var sourcePriority: Int = Int.MAX_VALUE,
        var starsGained: Double? = null,
        var forks: Double? = null,
        var bestSpark: List<Double> = emptyList(),
        var bestSparkline: String = "",
        var bestBlurb: String = "",
        var bestLang: String = "",
        var bestStars: Double = 0.0,
        var newestTime: Long = 0L,
        var createdAtSec: Long = 0L,
        var flags: Int = 0,
        var affectsStack: String = "",
        var tag: String = "",
        var matched: String = "",
        var crossSource: Boolean = false,
    )

    val byKey = LinkedHashMap<String, Accumulator>()

    fun ingest(sourceFeed: Feed?, tag: GitHubSourceTag, priority: Int) {
        if (sourceFeed == null) return
        sourceFeed.shown.forEachIndexed { rank, story ->
            val key = canonicalRepoKey(story) ?: story.id.lowercase()
            val acc = byKey[key]
            val gained = if (hasPeriodStarGain(story) && story.extra.isFinite() && story.extra > 0.0) {
                story.extra
            } else null
            val forks = repoForks(story)
            // Verified creation time from GitHub Search `created_at` or Trendshift `repository_created_at`.
            val verifiedCreated = when {
                story.createdAt > 0L -> story.createdAt
                tag == GitHubSourceTag.TRENDSHIFT && story.t > 0L -> story.t
                else -> 0L
            }

            if (acc == null) {
                byKey[key] = Accumulator(
                    key = key,
                    primary = story,
                    bestRank = rank,
                    sourcePriority = priority,
                    starsGained = gained,
                    forks = forks,
                    bestSpark = story.spark,
                    bestSparkline = story.sparkline,
                    bestBlurb = repoDescriptionLine(story),
                    bestLang = story.meta.trim(),
                    bestStars = if (story.score.isFinite()) story.score else 0.0,
                    newestTime = story.t,
                    createdAtSec = verifiedCreated,
                    flags = story.flags,
                    affectsStack = story.affectsStack,
                    tag = story.tag,
                    matched = story.matched,
                    crossSource = story.crossSource,
                ).apply {
                    sources.add(tag)
                    aliasIds.add(story.id)
                }
            } else {
                acc.sources.add(tag)
                acc.aliasIds.add(story.id)
                if (rank < acc.bestRank || (rank == acc.bestRank && priority < acc.sourcePriority)) {
                    acc.bestRank = rank
                    acc.sourcePriority = priority
                }
                if (gained != null && (acc.starsGained == null || gained > acc.starsGained!!)) {
                    acc.starsGained = gained
                }
                if (forks != null && forks > (acc.forks ?: -1.0)) acc.forks = forks
                if (verifiedCreated > 0L && (acc.createdAtSec == 0L || verifiedCreated < acc.createdAtSec)) {
                    acc.createdAtSec = verifiedCreated
                }
                // Keep real recorded spark snapshots from gh:* slots even when Trendshift also matched.
                if (story.spark.size > acc.bestSpark.size) {
                    acc.bestSpark = story.spark
                    acc.bestSparkline = story.sparkline
                }
                val desc = repoDescriptionLine(story)
                if (acc.bestBlurb.isEmpty() && desc.isNotEmpty()) acc.bestBlurb = desc
                if (acc.bestLang.isEmpty() && story.meta.isNotBlank()) acc.bestLang = story.meta.trim()
                if (story.score.isFinite() && story.score > acc.bestStars) acc.bestStars = story.score
                if (story.t > acc.newestTime) acc.newestTime = story.t
                acc.flags = acc.flags or story.flags
                if (acc.affectsStack.isEmpty() && story.affectsStack.isNotEmpty()) acc.affectsStack = story.affectsStack
                if (acc.tag.isEmpty() && story.tag.isNotEmpty()) acc.tag = story.tag
                if (acc.matched.isEmpty() && story.matched.isNotEmpty()) acc.matched = story.matched
                if (story.crossSource) acc.crossSource = true
                // Prefer gh:<id> as primary when available (for snapshot continuity) unless only ts:* exists.
                if (acc.primary.id.startsWith("ts:") && story.id.startsWith("gh:")) {
                    acc.primary = story
                }
            }
        }
    }

    ingest(activeTrending, GitHubSourceTag.TRENDING, priority = 0)
    ingest(activeTrendshift, GitHubSourceTag.TRENDSHIFT, priority = 1)
    ingest(activeNew, GitHubSourceTag.NEW, priority = 2)

    val rules = MuteRules.of(muted)
    val needle = query.trim().lowercase()
    val langNeedle = lang.trim()

    val mergedItems = ArrayList<Pair<Story, MergedRepoMeta>>(byKey.size)
    val langCounts = HashMap<String, Int>()
    var countInterest = 0
    var countSecurity = 0
    var countRising = 0
    var countUnread = 0
    var countSinceLastLook = 0

    for (acc in byKey.values) {
        val gained = acc.starsGained
        val isTsOrHtml = gained != null && gained > 0.0
        val mergedStory = acc.primary.copy(
            score = acc.bestStars,
            extra = if (isTsOrHtml) gained!! else acc.primary.extra,
            meta = acc.bestLang,
            blurb = acc.bestBlurb,
            t = acc.newestTime,
            flags = acc.flags,
            tag = acc.tag,
            matched = acc.matched,
            spark = acc.bestSpark,
            sparkline = acc.bestSparkline,
            affectsStack = acc.affectsStack,
            crossSource = acc.crossSource,
            createdAt = acc.createdAtSec,
            forks = acc.forks,
            // Preserve ts:* id prefix only if period stars came from Trendshift and no gh:* spark exists,
            // otherwise metadata carries `starsGained` explicitly with its unit.
        )
        if (!rules.isEmpty && rules.matches(mergedStory)) continue
        // Before the counts below, so language and unread chips match what is listed.
        val knownForks = acc.forks
        if (minForks > 0 && knownForks != null && knownForks < minForks) continue

        if (acc.bestLang.isNotEmpty()) {
            langCounts[acc.bestLang] = (langCounts[acc.bestLang] ?: 0) + 1
        }
        val createdAt = acc.createdAtSec.takeIf { it > 0L }
        val createdInPeriod = (GitHubSourceTag.NEW in acc.sources) ||
            (createdAt != null && nowSec > 0L && periodSec > 0L && (nowSec - createdAt) in 0L..periodSec)
        val meta = MergedRepoMeta(
            canonicalKey = acc.key,
            sources = acc.sources.toList(),
            aliasIds = acc.aliasIds.toSet(),
            bestRank = acc.bestRank,
            starsGained = gained,
            fromTrendshift = GitHubSourceTag.TRENDSHIFT in acc.sources,
            createdAtSec = createdAt,
            createdInPeriod = createdInPeriod,
        )

        val read = isRepoRead(mergedStory, seen, meta.aliasIds)
        if (mergedStory.has(Flags.INTEREST)) countInterest++
        if (mergedStory.has(Flags.SECURITY)) countSecurity++
        if (mergedStory.has(Flags.RISING)) countRising++
        if (!read) {
            countUnread++
            if (sinceLastLookSec > 0L && mergedStory.t > sinceLastLookSec) {
                countSinceLastLook++
            }
        }

        if (langNeedle.isNotEmpty() && !mergedStory.meta.equals(langNeedle, ignoreCase = true)) continue
        if (needle.isNotEmpty()) {
            val hit = mergedStory.title.lowercase().contains(needle) ||
                mergedStory.blurb.lowercase().contains(needle) ||
                mergedStory.meta.lowercase().contains(needle) ||
                meta.sourceBadgeText().lowercase().contains(needle)
            if (!hit) continue
        }
        val passesFilter = when (filter) {
            Filter.ALL -> true
            Filter.RISING -> mergedStory.has(Flags.RISING)
            Filter.SECURITY -> mergedStory.has(Flags.SECURITY)
            Filter.INTERESTS -> mergedStory.has(Flags.INTEREST)
            Filter.UNREAD -> !read
            Filter.SINCE_LAST_LOOK -> !read && (sinceLastLookSec <= 0L || mergedStory.t > sinceLastLookSec)
        }
        if (!passesFilter) continue

        mergedItems.add(mergedStory to meta)
    }

    val comparator: Comparator<Pair<Story, MergedRepoMeta>> = when (sort) {
        GitHubSort.RANKED -> compareBy<Pair<Story, MergedRepoMeta>> { it.second.bestRank }
            .thenByDescending { it.second.sources.size }
            .thenByDescending { it.first.score }
            .thenBy { it.second.canonicalKey }
        GitHubSort.STARS -> compareByDescending<Pair<Story, MergedRepoMeta>> { it.first.score }
            .thenBy { it.second.bestRank }
            .thenBy { it.second.canonicalKey }
        GitHubSort.NEWEST -> compareByDescending<Pair<Story, MergedRepoMeta>> { it.first.t }
            .thenBy { it.second.bestRank }
            .thenBy { it.second.canonicalKey }
    }
    mergedItems.sortWith(comparator)

    val matching = mergedItems.size
    val page = mergedItems.take(limit.coerceAtLeast(1))
    val shown = page.map { it.first }
    val metaById = page.associate { (s, m) -> s.id to m }

    val langs = langCounts.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(12)
        .map { Lang(it.key, it.value) }

    val fetched = listOfNotNull(activeTrending?.fetched, activeTrendshift?.fetched, activeNew?.fetched)
        .maxOrNull() ?: nowSec
    val notices = listOfNotNull(activeTrending?.notice, activeTrendshift?.notice, activeNew?.notice)
        .distinct()
        .joinToString(" · ")
        .ifEmpty { null }

    val relevantFailures = failedSources.filter { f ->
        sourceFilter == GitHubSourceFilter.ALL ||
            (sourceFilter == GitHubSourceFilter.TRENDING && f == GitHubSourceTag.TRENDING) ||
            (sourceFilter == GitHubSourceFilter.TRENDSHIFT && f == GitHubSourceTag.TRENDSHIFT) ||
            (sourceFilter == GitHubSourceFilter.NEW && f == GitHubSourceTag.NEW)
    }.distinct()
    val loadedNames = buildList {
        if (activeTrending != null) add(GitHubSourceTag.TRENDING.label)
        if (activeTrendshift != null) add(GitHubSourceTag.TRENDSHIFT.label)
        if (activeNew != null) add(GitHubSourceTag.NEW.label)
    }
    val partialNote = if (relevantFailures.isNotEmpty() && loadedNames.isNotEmpty()) {
        val failedStr = relevantFailures.joinToString(" & ") { it.label }
        val shownStr = loadedNames.joinToString(" & ")
        "Couldn't load $failedStr · showing $shownStr."
    } else null

    val feed = Feed(
        hotBars = emptyList(),
        newBars = emptyList(),
        shown = shown,
        peak = shown.maxOfOrNull { it.score }?.coerceAtLeast(1.0) ?: 1.0,
        peakHeat = shown.maxOfOrNull { it.heat }?.coerceAtLeast(1.0) ?: 1.0,
        total = byKey.size.toLong(),
        fetched = fetched,
        stale = false,
        hidden = (activeTrending?.hidden ?: 0) + (activeNew?.hidden ?: 0),
        matching = matching,
        derived = false,
        topics = activeTrending?.topics ?: activeNew?.topics ?: emptyList(),
        langs = langs,
        counts = Counts(
            security = countSecurity,
            interest = countInterest,
            rising = countRising,
            unread = countUnread,
        ),
        notice = notices,
    )
    return MergedGitHubFeed(
        feed = feed,
        metaById = metaById,
        partialFailureNote = partialNote,
        sinceLastLookCount = countSinceLastLook,
    )
}

/** Count stories newer than [sinceSec] that are not yet read. */
fun countSinceLastLooked(
    stories: List<Story>,
    sinceSec: Long,
    seen: Set<String>,
    aliasById: Map<String, Set<String>> = emptyMap(),
): Int {
    if (sinceSec <= 0L || stories.isEmpty()) return 0
    return stories.count { story ->
        story.t > sinceSec && !isRepoRead(story, seen, aliasById[story.id].orEmpty())
    }
}

/** Filter stories to only unread items newer than [sinceSec]. */
fun filterSinceLastLooked(
    stories: List<Story>,
    sinceSec: Long,
    seen: Set<String>,
    aliasById: Map<String, Set<String>> = emptyMap(),
): List<Story> {
    if (sinceSec <= 0L) return stories
    return stories.filter { story ->
        story.t > sinceSec && !isRepoRead(story, seen, aliasById[story.id].orEmpty())
    }
}
