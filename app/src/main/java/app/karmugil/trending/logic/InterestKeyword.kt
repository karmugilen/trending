package app.karmugil.trending.logic

/**
 * Pick a topic keyword from a story for "More / less like this", and apply it
 * to the local interests list. Pure; unit-tested in [InterestKeywordTest].
 */

private val STOP_WORDS = setOf(
    "a", "an", "the", "and", "or", "but", "if", "then", "else", "when", "at", "by",
    "for", "with", "about", "against", "between", "into", "through", "during",
    "before", "after", "above", "below", "to", "from", "up", "down", "in", "out",
    "on", "off", "over", "under", "again", "further", "once", "here", "there",
    "all", "any", "both", "each", "few", "more", "most", "other", "some", "such",
    "no", "nor", "not", "only", "own", "same", "so", "than", "too", "very", "can",
    "will", "just", "don", "should", "now", "is", "are", "was", "were", "be",
    "been", "being", "have", "has", "had", "do", "does", "did", "of", "as", "it",
    "its", "this", "that", "these", "those", "i", "you", "he", "she", "we", "they",
    "my", "your", "his", "her", "our", "their", "what", "which", "who", "whom",
    "how", "why", "where", "new", "old", "via", "using", "use", "used", "vs",
    "show", "hn", "ask", "tell", "like", "get", "got", "make", "made", "first",
    "one", "two", "three", "open", "source", "free", "best", "top", "based",
)

/**
 * Best single keyword for interest add/remove.
 * Prefers an already-matched interest, then GitHub language meta, then a
 * significant title token.
 */
fun interestKeywordFor(story: Story): String? {
    val matched = story.matched.trim()
    if (matched.isNotEmpty()) return matched.take(40)

    if (story.id.startsWith("gh:")) {
        val lang = story.meta.trim()
        if (lang.length in 2..32 && lang.all { it.isLetterOrDigit() || it == '#' || it == '+' || it == '-' || it == '.' || it == ' ' }) {
            val cleaned = lang.substringBefore(',').trim()
            if (cleaned.length in 2..24) return cleaned
        }
        // owner/repo → repo name
        val title = story.title.trim()
        val slash = title.indexOf('/')
        if (slash in 1 until title.lastIndex) {
            val repo = title.substring(slash + 1).substringBefore(' ').trim()
            if (repo.length in 2..40 && repo.any { it.isLetter() }) return repo
        }
    }

    return titleKeywords(story.title).firstOrNull()
}

/** Significant title tokens, longest first among the first few candidates. */
fun titleKeywords(title: String, limit: Int = 3): List<String> {
    val tokens = title
        .lowercase()
        .replace(Regex("[^a-z0-9#+.\\-\\s]"), " ")
        .split(Regex("\\s+"))
        .map { it.trim('.', '-', '#') }
        .filter { it.length in 2..32 }
        .filter { it !in STOP_WORDS }
        .filter { !it.all { ch -> ch.isDigit() } }
        .distinct()
    return tokens.sortedByDescending { it.length }.take(limit)
}

/** Whether [word] is already in [interests] (case-insensitive). */
fun interestsContain(interests: List<String>, word: String): Boolean {
    val key = word.trim().lowercase()
    if (key.isEmpty()) return false
    return interests.any { it.trim().equals(key, ignoreCase = true) }
}

/** Add [word] to interests (trimmed, de-duped, capped). */
fun addInterest(interests: List<String>, word: String, max: Int = 12): List<String> {
    val trimmed = word.trim()
    if (trimmed.isEmpty()) return interests
    if (interestsContain(interests, trimmed)) return interests
    return (interests + trimmed).take(max)
}

/** Remove [word] from interests (case-insensitive). */
fun removeInterest(interests: List<String>, word: String): List<String> {
    val key = word.trim()
    if (key.isEmpty()) return interests
    return interests.filterNot { it.equals(key, ignoreCase = true) }
}
