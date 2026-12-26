package app.karmugil.trending.logic

import app.karmugil.trending.data.WorldFeed

/** Maximum saved mute entries. */
const val MAX_MUTED = 100

/**
 * Normalize a user mute entry: trim, lowercase, collapse spaces, strip URL scheme,
 * leading "www.", path/query/fragment and port when it looks like a URL, and return
 * null when blank.
 */
fun normalizeMute(text: String): String? {
    val trimmed = text.trim().lowercase()
    if (trimmed.isEmpty()) return null

    var s = trimmed.replace(Regex("\\s+"), " ")
    val hasScheme = s.contains("://")
    val noSpaces = ' ' !in s
    val startsWww = noSpaces && s.startsWith("www.")
    val slashIdx = if (noSpaces) s.indexOfAny(charArrayOf('/', '?', '#')) else -1
    val looksLikeHostPath = slashIdx > 0 && '.' in s.substring(0, slashIdx)

    if (hasScheme || startsWww || looksLikeHostPath) {
        if (hasScheme) {
            s = s.substringAfter("://")
        }
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        // Strip optional userinfo and port from URL authority.
        if ('@' in s) s = s.substringAfterLast('@')
        val colon = s.indexOf(':')
        if (colon >= 0) s = s.substring(0, colon)
        s = s.removePrefix("www.").trim('.')
    }

    return s.ifBlank { null }
}

/** Prepend a normalized mute entry when new; caps at [max]. */
fun addMute(current: List<String>, entry: String, max: Int = MAX_MUTED): List<String> {
    val key = normalizeMute(entry) ?: return current
    if (max <= 0) return emptyList()
    if (current.any { it.equals(key, ignoreCase = true) }) return current
    return (listOf(key) + current).take(max)
}

/** Remove any mute entry matching [entry] (raw or normalized). */
fun removeMute(current: List<String>, entry: String): List<String> {
    val raw = entry.trim().lowercase()
    val key = normalizeMute(entry)
    if (raw.isEmpty() && key == null) return current
    return current.filterNot { item ->
        item.equals(raw, ignoreCase = true) || (key != null && item.equals(key, ignoreCase = true))
    }
}

/**
 * True when [story] matches any entry in [muted].
 *
 * - An entry containing a dot and no spaces matches the story domain or a subdomain
 *   of it, and also matches whole words such as "node.js" in the title.
 * - Any other entry matches whole words or phrases in the title, blurb, or repo name,
 *   ignoring case.
 */
fun isMuted(story: Story, muted: List<String>): Boolean =
    isMutedFields(
        title = story.title,
        blurb = story.blurb,
        url = story.url,
        domain = story.domain,
        muted = muted,
    )

/** True when [alert] matches any entry in [muted]. */
fun isMuted(alert: Alert, muted: List<String>): Boolean =
    isMutedFields(
        title = alert.title,
        blurb = alert.blurb,
        url = alert.url,
        domain = "",
        muted = muted,
    )

private fun isMutedFields(
    title: String,
    blurb: String,
    url: String,
    domain: String,
    muted: List<String>,
): Boolean {
    if (muted.isEmpty()) return false
    val storyDomain = cleanHost(domain)
    val urlHost = cleanHost(hostFromUrl(url))
    val repoName = githubRepoFromUrl(url)
    val titleNorm = normalizeSpaces(title.lowercase())
    val blurbNorm = normalizeSpaces(blurb.lowercase())
    val repoNorm = repoName.lowercase()

    for (raw in muted) {
        val entry = normalizeMute(raw) ?: continue
        if ('.' in entry && ' ' !in entry) {
            if (matchesDomain(storyDomain, entry) ||
                matchesDomain(urlHost, entry) ||
                containsWholePhrase(titleNorm, entry)
            ) {
                return true
            }
        } else {
            if (containsWholePhrase(titleNorm, entry) ||
                containsWholePhrase(blurbNorm, entry) ||
                containsWholePhrase(repoNorm, entry)
            ) {
                return true
            }
        }
    }
    return false
}

/**
 * Filter muted stories out of [feed], slicing to [limit] and adjusting [Feed.matching]
 * and [Feed.counts] so "Show more" counts and paging stay accurate.
 */
fun filterFeed(
    feed: Feed,
    muted: List<String>,
    limit: Int,
    seen: Set<String> = emptySet(),
): Feed {
    if (muted.isEmpty()) return feed
    val visible = ArrayList<Story>(feed.shown.size)
    var dropSec = 0
    var dropInt = 0
    var dropRising = 0
    var dropUnread = 0
    for (story in feed.shown) {
        if (isMuted(story, muted)) {
            if (story.has(Flags.SECURITY)) dropSec++
            if (story.has(Flags.INTEREST)) dropInt++
            if (story.has(Flags.RISING)) dropRising++
            if (story.id !in seen) dropUnread++
        } else {
            visible.add(story)
        }
    }
    val dropped = feed.shown.size - visible.size
    val page = visible.take(limit.coerceAtLeast(1))
    val matching = when {
        // Every matching story was inspected: visible.size is the exact remaining total.
        feed.matching <= feed.shown.size -> visible.size
        // Core hit its fetch cap and we are already showing every unmuted story from it.
        page.size == visible.size -> page.size
        // More stories sit beyond the fetch cap: subtract the muted ones we saw.
        else -> (feed.matching - dropped).coerceAtLeast(visible.size)
    }
    val peak = page.maxOfOrNull { it.score }?.coerceAtLeast(1.0) ?: 1.0
    val peakHeat = page.maxOfOrNull { it.heat }?.coerceAtLeast(1.0) ?: 1.0
    val counts = Counts(
        security = (feed.counts.security - dropSec).coerceAtLeast(0),
        interest = (feed.counts.interest - dropInt).coerceAtLeast(0),
        rising = (feed.counts.rising - dropRising).coerceAtLeast(0),
        unread = (feed.counts.unread - dropUnread).coerceAtLeast(0),
    )
    return feed.copy(
        shown = page,
        matching = matching,
        peak = peak,
        peakHeat = peakHeat,
        counts = counts,
    )
}

/** Remove muted stories from every section of a Radar [Briefing]. */
fun filterBriefing(briefing: Briefing, muted: List<String>): Briefing {
    if (muted.isEmpty()) return briefing
    return briefing.copy(
        brokeOut = briefing.brokeOut.filterNot { isMuted(it, muted) },
        affectsYou = briefing.affectsYou.filterNot { isMuted(it, muted) },
        crossSource = briefing.crossSource.filterNot { isMuted(it, muted) },
        forYou = briefing.forYou.filterNot { isMuted(it, muted) },
    )
}

/** Remove muted items from a Wikipedia [WorldFeed]. */
fun filterWorldFeed(feed: WorldFeed, muted: List<String>): WorldFeed {
    if (muted.isEmpty()) return feed
    return feed.copy(
        news = feed.news.filterNot { isMuted(it.toStory(), muted) },
        mostRead = feed.mostRead.filterNot { isMuted(it.toStory(), muted) },
    )
}

private fun matchesDomain(host: String, entry: String): Boolean {
    if (host.isEmpty()) return false
    return host == entry || host.endsWith(".$entry")
}

private fun cleanHost(host: String): String =
    host.trim().lowercase().removePrefix("www.").trim('.')

private fun hostFromUrl(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return ""
    val afterScheme = if ("://" in trimmed) trimmed.substringAfter("://") else return ""
    var authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    if ('@' in authority) authority = authority.substringAfterLast('@')
    return authority.substringBefore(':')
}

private fun githubRepoFromUrl(url: String): String {
    val host = cleanHost(hostFromUrl(url))
    if (host != "github.com") return ""
    val path = url.trim().substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#')
    val parts = path.split('/').filter { it.isNotEmpty() }
    if (parts.size < 2) return ""
    return "${parts[0]}/${parts[1]}"
}

private fun normalizeSpaces(text: String): String {
    if (text.isEmpty()) return ""
    return text.replace(Regex("\\s+"), " ").trim()
}

private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

private fun containsWholePhrase(haystack: String, needle: String): Boolean {
    if (haystack.isEmpty() || needle.isEmpty()) return false
    var index = haystack.indexOf(needle)
    while (index >= 0) {
        val end = index + needle.length
        val leftOk = index == 0 || !isWordChar(haystack[index - 1])
        val rightOk = end == haystack.length || !isWordChar(haystack[end])
        if (leftOk && rightOk) return true
        index = haystack.indexOf(needle, startIndex = index + 1)
    }
    return false
}
