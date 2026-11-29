package app.karmugil.trending.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeenMarksTest {
    private val marks: SeenMarks = DefaultSeenMarks

    @Test
    fun markSeenPrependsAndCaps() {
        assertNull(marks.markSeen(listOf("a"), "a"))
        assertEquals(listOf("b", "a"), marks.markSeen(listOf("a"), "b"))
        val many = (1..200).map { "id$it" }
        val next = marks.markSeen(many, "new", max = 200)!!
        assertEquals(200, next.size)
        assertEquals("new", next.first())
        assertTrue("id200" !in next)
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
    fun mergeBriefingIdsDedupes() {
        val merged = marks.mergeBriefingIds(
            current = listOf("a", "b"),
            briefingIds = listOf("b", "c"),
            max = 300,
        )
        assertEquals(listOf("b", "c", "a"), merged)
        assertEquals(listOf("a"), marks.mergeBriefingIds(listOf("a"), emptyList()))
    }
}
