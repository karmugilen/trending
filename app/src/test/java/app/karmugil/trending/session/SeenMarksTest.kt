package app.karmugil.trending.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeenMarksTest {
    private val marks: SeenMarks = DefaultSeenMarks

    @Test
    fun markSeenPrependsAndCapsAt3000() {
        assertEquals(3000, SeenMarks.MAX_SEEN)
        assertNull(marks.markSeen(listOf("a"), "a"))
        assertNull(marks.markSeen(listOf("a"), ""))
        assertEquals(listOf("b", "a"), marks.markSeen(listOf("a"), "b"))

        val many = (1..3000).map { "id$it" }
        val next = marks.markSeen(many, "new")!!
        assertEquals(3000, next.size)
        assertEquals("new", next.first())
        assertEquals("id2999", next.last())
        assertTrue("id3000" !in next)
    }

    @Test
    fun markUnseenAndClearRestore() {
        assertEquals(listOf("a"), marks.markUnseen(listOf("a", "b"), "b"))
        val (before, next) = marks.clear(listOf("x", "y"))
        assertEquals(listOf("x", "y"), before)
        assertTrue(next.isEmpty())
        assertEquals(listOf("z"), marks.restore(listOf("z")))
    }

    @Test
    fun mergeBriefingIdsDedupesNewestFirstAndCapsAt3000() {
        val merged = marks.mergeBriefingIds(
            current = listOf("a", "b"),
            briefingIds = listOf("b", "c"),
        )
        assertEquals(listOf("b", "c", "a"), merged)
        assertEquals(listOf("a"), marks.mergeBriefingIds(listOf("a"), emptyList()))

        val existing = (1..2998).map { "old$it" }
        val fresh = (1..5).map { "new$it" }
        val capped = marks.mergeBriefingIds(existing, fresh)
        assertEquals(3000, capped.size)
        assertEquals(fresh, capped.take(5))
        assertEquals("old2995", capped.last())
        assertTrue("old2996" !in capped)
    }
}
