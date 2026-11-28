package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterestKeywordTest {
    private fun story(
        id: String = "hn:1",
        title: String = "Rust async runtime tips",
        meta: String = "",
        matched: String = "",
    ) = Story(
        id = id, title = title, url = "u", talk = "", score = 1.0, extra = 0.0,
        meta = meta, blurb = "", t = 1L, matched = matched,
    )

    @Test
    fun prefersMatchedInterest() {
        assertEquals("kotlin", interestKeywordFor(story(matched = "kotlin", title = "Something else")))
    }

    @Test
    fun githubUsesLanguageThenRepo() {
        assertEquals("Rust", interestKeywordFor(story(id = "gh:1", title = "foo/bar", meta = "Rust")))
        assertEquals("sqlite-vec", interestKeywordFor(story(id = "gh:2", title = "asg017/sqlite-vec", meta = "")))
    }

    @Test
    fun titleSkipsStopWords() {
        val words = titleKeywords("The new Rust guide for the best async tips")
        assertTrue(words.contains("rust") || words.contains("async") || words.contains("guide"))
        assertFalse(words.contains("the"))
        assertFalse(words.contains("new"))
        assertFalse(words.contains("for"))
    }

    @Test
    fun addAndRemoveAreCaseInsensitive() {
        val added = addInterest(listOf("Rust"), "rust")
        assertEquals(listOf("Rust"), added)
        val grown = addInterest(listOf("Rust"), "linux")
        assertEquals(listOf("Rust", "linux"), grown)
        assertTrue(interestsContain(grown, "LINUX"))
        assertEquals(listOf("linux"), removeInterest(grown, "rust"))
        assertNull(interestKeywordFor(story(title = "The a an")))
    }
}
