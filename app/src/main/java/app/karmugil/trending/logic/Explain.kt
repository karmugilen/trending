package app.karmugil.trending.logic

/**
 * Plain-language "Why it's trending" caption for a story card, built only from fields the
 * feed already has (score, comments/period stars, age, flags).
 *
 * Pure: returns structured [Why] parts, the UI turns them into localized text
 * (strings.xml `ui_why_*`). Unit-tested in `ExplainTest`.
 */

/** What kind of row a story is. Decides what [Story.score] and [Story.extra] mean. */
enum class StoryKind {
    /** Hacker News: score = points, extra = comments. */
    HN,
    /** GitHub official Trending: score = total stars, extra = stars gained this period. */
    GH_TRENDING,
    /** New GitHub repo: score = stars since it was created, extra = forks. */
    GH_NEW;

    companion object {
        fun of(story: Story): StoryKind = when {
            story.id.startsWith("gh:trending:") -> GH_TRENDING
            story.id.startsWith("gh:") -> GH_NEW
            else -> HN
        }
    }
}

/** GitHub Trending period a story's period-stars count covers. */
enum class Period { TODAY, WEEK, MONTH }

enum class SpanUnit { MINUTES, HOURS, DAYS }

/** A rounded, human-sized duration: "45 minutes", "2 hours", "3 days". */
data class Span(val amount: Int, val unit: SpanUnit)

/** One piece of the caption, in display order. */
sealed interface Why {
    /** "Up 120 points in 2 hours". */
    data class Points(val amount: Long, val span: Span) : Why
    /** "120 stars in its first 5 hours". */
    data class NewStars(val amount: Long, val span: Span) : Why
    /** "+340 stars this week". */
    data class PeriodStars(val amount: Long, val period: Period) : Why
    /** "12k stars in total" (Trending row with no period count). */
    data class TotalStars(val amount: Long) : Why
    /** "85 comments". */
    data class Comments(val count: Int) : Why
    /** "Affects lodash, which you use". */
    data class AffectsYou(val name: String) : Why
    /** "Security issue: CVE-2026-1234" (tag may be empty). */
    data class Security(val tag: String) : Why
    /** "Matches your interest “rust”". */
    data class Interest(val word: String) : Why
    /** "Talked about on Hacker News and GitHub". */
    data object BothSites : Why
}

/** Most parts a caption may have, so it stays one line. */
const val MAX_WHY_PARTS = 3

/** Rounds [seconds] to a readable span; under a minute counts as 1 minute. */
fun spanOf(seconds: Long): Span {
    val s = seconds.coerceAtLeast(0)
    val minutes = s / 60
    val hours = s / 3600
    val days = s / 86_400
    return when {
        hours < 1 -> Span(minutes.coerceAtLeast(1).toInt(), SpanUnit.MINUTES)
        days < 2 -> Span(hours.toInt(), SpanUnit.HOURS)
        else -> Span(days.toInt(), SpanUnit.DAYS)
    }
}

/** Period a GitHub Trending tab hours value stands for (1 = today, 6 = week, 24 = month). */
fun periodForHours(hours: Int): Period = when (hours) {
    24 -> Period.MONTH
    6 -> Period.WEEK
    else -> Period.TODAY
}

/**
 * Builds the caption parts for [story]: one growth number first, then comments
 * (Hacker News), then at most the strongest reasons from flags. Empty when there
 * is nothing worth saying.
 *
 * @param period which Trending period [Story.extra] covers; only used for [StoryKind.GH_TRENDING].
 */
fun explain(story: Story, nowSec: Long, kind: StoryKind = StoryKind.of(story), period: Period = Period.TODAY): List<Why> {
    val parts = ArrayList<Why>(MAX_WHY_PARTS)
    val score = story.score.toLong()
    val age = if (story.t in 1..nowSec) spanOf(nowSec - story.t) else null

    when (kind) {
        StoryKind.HN -> {
            if (score >= 1 && age != null) parts += Why.Points(score, age)
            val comments = story.extra.toInt()
            if (comments >= 1) parts += Why.Comments(comments)
        }
        StoryKind.GH_TRENDING -> {
            val gained = story.extra.toLong()
            when {
                gained >= 1 -> parts += Why.PeriodStars(gained, period)
                score >= 1 -> parts += Why.TotalStars(score)
            }
        }
        StoryKind.GH_NEW -> {
            if (score >= 1 && age != null) parts += Why.NewStars(score, age)
        }
    }

    val stack = story.affectsStack.trim()
    when {
        stack.isNotEmpty() -> parts += Why.AffectsYou(stack)
        story.has(Flags.SECURITY) -> parts += Why.Security(story.tag.trim())
    }
    if (story.has(Flags.INTEREST) && story.matched.isNotBlank()) parts += Why.Interest(story.matched.trim())
    if (story.crossSource || story.has(Flags.CROSS_SOURCE)) parts += Why.BothSites

    return parts.take(MAX_WHY_PARTS)
}

/** Formats [span] with the same wording the UI strings use (for tests and plain callers). */
fun formatSpan(span: Span): String = when (span.unit) {
    SpanUnit.MINUTES -> if (span.amount == 1) "1 minute" else "${span.amount} minutes"
    SpanUnit.HOURS -> if (span.amount == 1) "1 hour" else "${span.amount} hours"
    SpanUnit.DAYS -> if (span.amount == 1) "1 day" else "${span.amount} days"
}

/**
 * English caption for tests and non-Compose callers. Prefer [formatWhyLocalized] in the UI
 * so strings stay in `strings.xml`.
 */
fun formatWhy(parts: List<Why>, compactNumber: (Long) -> String = { it.toString() }): String {
    if (parts.isEmpty()) return ""
    return parts.joinToString(" · ") { part ->
        when (part) {
            is Why.Points -> "Up ${compactNumber(part.amount)} points in ${formatSpan(part.span)}"
            is Why.NewStars -> "${compactNumber(part.amount)} stars in its first ${formatSpan(part.span)}"
            is Why.PeriodStars -> when (part.period) {
                Period.TODAY -> "+${compactNumber(part.amount)} stars today"
                Period.WEEK -> "+${compactNumber(part.amount)} stars this week"
                Period.MONTH -> "+${compactNumber(part.amount)} stars this month"
            }
            is Why.TotalStars -> "${compactNumber(part.amount)} stars in total"
            is Why.Comments -> if (part.count == 1) "1 comment" else "${part.count} comments"
            is Why.AffectsYou -> "Affects ${part.name}, which you use"
            is Why.Security -> if (part.tag.isEmpty()) "Security issue" else "Security issue: ${part.tag}"
            is Why.Interest -> "Matches your interest “${part.word}”"
            Why.BothSites -> "Talked about on Hacker News and GitHub"
        }
    }
}
