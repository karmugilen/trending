package app.karmugil.trending.session

import app.karmugil.trending.logic.Story
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterestEditsTest {
    private val edits: InterestEdits = DefaultInterestEdits

    @Test
    fun addRemoveCaseInsensitiveAndCap() {
        assertEquals(listOf("Rust"), edits.add(listOf("Rust"), "rust"))
        assertEquals(listOf("Rust", "linux"), edits.add(listOf("Rust"), "linux"))
        assertTrue(edits.contains(listOf("Rust", "linux"), "LINUX"))
        assertEquals(listOf("linux"), edits.remove(listOf("Rust", "linux"), "rust"))
        assertEquals(emptyList<String>(), edits.add(emptyList(), "  "))
        val capped = edits.add((1..12).map { "w$it" }, "extra", max = 12)
        assertEquals(12, capped.size)
        assertFalse(edits.contains(capped, "extra"))
    }

    @Test
    fun keywordForDelegatesToPicker() {
        val story = Story(
            id = "hn:1", title = "Zig language tips", url = "u", talk = "",
            score = 1.0, extra = 0.0, meta = "", blurb = "", t = 1L, matched = "zig",
        )
        assertEquals("zig", edits.keywordFor(story))
    }
}
