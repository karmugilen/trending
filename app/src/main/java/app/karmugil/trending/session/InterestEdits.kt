package app.karmugil.trending.session

import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.interestKeywordFor
import app.karmugil.trending.logic.interestsContain

/**
 * Interest keyword edits for “More / less like this”.
 *
 * Depth: add/remove/cap rules for the local interests list.
 * Seam: ViewModel adapts these list results onto Settings; keyword picking
 * stays in [interestKeywordFor] for Screen locality.
 */
interface InterestEdits {
    fun add(interests: List<String>, word: String, max: Int = 12): List<String>
    fun remove(interests: List<String>, word: String): List<String>
    fun keywordFor(story: Story): String? = interestKeywordFor(story)
    fun contains(interests: List<String>, word: String): Boolean = interestsContain(interests, word)
}

/** Default interest-edit rules. */
object DefaultInterestEdits : InterestEdits {
    override fun add(interests: List<String>, word: String, max: Int): List<String> {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return interests
        if (interestsContain(interests, trimmed)) return interests
        return (interests + trimmed).take(max)
    }

    override fun remove(interests: List<String>, word: String): List<String> {
        val key = word.trim()
        if (key.isEmpty()) return interests
        return interests.filterNot { it.equals(key, ignoreCase = true) }
    }
}
