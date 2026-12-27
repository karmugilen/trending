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

    var s = collapseAsciiSpaces(trimmed)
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

/**
 * Pre-normalized mute rules prepared once per list so filtering hundreds of stories
 * does not repeat entry normalization or regex compilation.
 */
class MuteRules private constructor(
    internal val domainEntries: List<String>,
    internal val phraseEntries: List<String>,
) {
    val isEmpty: Boolean get() = domainEntries.isEmpty() && phraseEntries.isEmpty()

    fun matches(story: Story): Boolean = matchesFields(
        title = story.title,
        blurb = story.blurb,
        url = story.url,
        domain = story.domain,
    )

    fun matches(alert: Alert): Boolean = matchesFields(
        title = alert.title,
        blurb = alert.blurb,
        url = alert.url,
        domain = "",
    )

    private fun matchesFields(
        title: String,
        blurb: String,
        url: String,
        domain: String,
    ): Boolean {
        if (isEmpty) return false

        if (domainEntries.isNotEmpty()) {
            val storyDomain = cleanHost(domain)
            val urlHost = cleanHost(hostFromUrl(url))
            if (storyDomain.isNotEmpty() || urlHost.isNotEmpty()) {
                for (entry in domainEntries) {
                    if (matchesDomain(storyDomain, entry) || matchesDomain(urlHost, entry)) {
                        return true
                    }
                }
            }
        }

        val titleNorm = normalizeSpaces(title.lowercase())
        if (domainEntries.isNotEmpty() && titleNorm.isNotEmpty()) {
            for (entry in domainEntries) {
                if (containsWholePhrase(titleNorm, entry)) return true
            }
        }

        if (phraseEntries.isEmpty()) return false

        if (titleNorm.isNotEmpty()) {
            for (entry in phraseEntries) {
                if (containsWholePhrase(titleNorm, entry)) return true
            }
        }

        val blurbNorm = normalizeSpaces(blurb.lowercase())
        if (blurbNorm.isNotEmpty()) {
            for (entry in phraseEntries) {
                if (containsWholePhrase(blurbNorm, entry)) return true
            }
        }

        val repoNorm = githubRepoFromUrl(url).lowercase()
        if (repoNorm.isNotEmpty()) {
            for (entry in phraseEntries) {
                if (containsWholePhrase(repoNorm, entry)) return true
            }
        }
        return false
    }

    companion object {
        val EMPTY = MuteRules(emptyList(), emptyList())

        private val cacheLock = Any()
        @Volatile private var cachedSource: List<String>? = null
        @Volatile private var cachedRules: MuteRules = EMPTY

        /** Prepare rules once for [muted], reusing the cached instance when the list is unchanged. */
        fun of(muted: List<String>): MuteRules {
            if (muted.isEmpty()) return EMPTY
            val prevSource = cachedSource
            val prevRules = cachedRules
            if (prevSource != null && (prevSource === muted || prevSource == muted)) {
                return prevRules
            }
            val compiled = compile(muted)
            synchronized(cacheLock) {
                cachedSource = muted.toList()
                cachedRules = compiled
            }
            return compiled
        }

        /** Compile [muted] without touching the cache. */
        fun compile(muted: List<String>): MuteRules {
            if (muted.isEmpty()) return EMPTY
            val domains = LinkedHashSet<String>()
            val phrases = LinkedHashSet<String>()
            for (raw in muted) {
                val entry = normalizeMute(raw) ?: continue
                if ('.' in entry && ' ' !in entry) {
                    domains.add(entry)
                } else {
                    phrases.add(entry)
                }
            }
            if (domains.isEmpty() && phrases.isEmpty()) return EMPTY
            return MuteRules(domains.toList(), phrases.toList())
        }
    }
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
fun isMuted(story: Story, muted: List<String>): Boolean {
    if (muted.isEmpty()) return false
    return MuteRules.of(muted).matches(story)
}

/** True when [alert] matches any entry in [muted]. */
fun isMuted(alert: Alert, muted: List<String>): Boolean {
    if (muted.isEmpty()) return false
    return MuteRules.of(muted).matches(alert)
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
    val rules = MuteRules.of(muted)
    if (rules.isEmpty) {
        // Nothing muted, but the caller may have fetched more rows than one page.
        val page = feed.shown.take(limit.coerceAtLeast(1))
        // Past the core's own cap there is nothing left to load.
        val matching = if (limit > feed.shown.size) feed.shown.size else feed.matching
        if (page.size == feed.shown.size && matching == feed.matching) return feed
        return feed.copy(shown = page, matching = matching)
    }
    val visible = ArrayList<Story>(feed.shown.size)
    var dropSec = 0
    var dropInt = 0
    var dropRising = 0
    var dropUnread = 0
    for (story in feed.shown) {
        if (rules.matches(story)) {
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
    val rules = MuteRules.of(muted)
    if (rules.isEmpty) return briefing
    return briefing.copy(
        brokeOut = briefing.brokeOut.filterNot(rules::matches),
        affectsYou = briefing.affectsYou.filterNot(rules::matches),
        crossSource = briefing.crossSource.filterNot(rules::matches),
        forYou = briefing.forYou.filterNot(rules::matches),
    )
}

/** Remove muted items from a Wikipedia [WorldFeed]. */
fun filterWorldFeed(feed: WorldFeed, muted: List<String>): WorldFeed {
    val rules = MuteRules.of(muted)
    if (rules.isEmpty) return feed
    return feed.copy(
        news = feed.news.filterNot { rules.matches(it.toStory()) },
        mostRead = feed.mostRead.filterNot { rules.matches(it.toStory()) },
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

private fun isAsciiSpace(c: Char): Boolean =
    c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C'

private fun collapseAsciiSpaces(text: String): String {
    if (text.isEmpty()) return ""
    val sb = StringBuilder(text.length)
    var prevSpace = false
    for (i in 0 until text.length) {
        val c = text[i]
        if (isAsciiSpace(c)) {
            if (!prevSpace) {
                sb.append(' ')
                prevSpace = true
            }
        } else {
            sb.append(c)
            prevSpace = false
        }
    }
    return sb.toString()
}

private fun normalizeSpaces(text: String): String {
    if (text.isEmpty()) return ""
    return collapseAsciiSpaces(text).trim()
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
