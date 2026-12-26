package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoversTest {

    private fun story(
        id: String,
        title: String = id,
        heat: Double = 0.0,
        extra: Double = 0.0,
        score: Double = 10.0,
    ): Story = Story(
        id = id,
        title = title,
        url = "https://example.com/$id",
        talk = "",
        score = score,
        extra = extra,
        meta = "",
        blurb = "",
        t = 1_700_000_000L,
        heat = heat,
    )

    @Test
    fun topMovers_ranksByHeat_andCapsAtLimit() {
        val stories = (1..30).map { i ->
            story(id = "hn:$i", title = "Post $i", heat = i.toDouble())
        }
        val movers = topMovers(stories, limit = 20)

        assertEquals(20, movers.size)
        assertEquals("hn:30", movers.first().id)
        assertEquals("hn:11", movers.last().id)
        assertEquals(0, movers.first().colorIndex)
        assertEquals(19, movers.last().colorIndex)
        val shareSum = movers.sumOf { it.share.toDouble() }
        assertEquals(1.0, shareSum, 0.02)
    }

    @Test
    fun topMovers_dropsSlowRows() {
        val stories = listOf(
            story("hn:a", heat = 0.5),
            story("hn:b", heat = 12.0),
        )
        val movers = topMovers(stories, limit = 20, minSpeed = 1.0)
        assertEquals(1, movers.size)
        assertEquals("hn:b", movers.single().id)
        assertEquals(1f, movers.single().share, 0.001f)
    }

    @Test
    fun ghTrending_prefersPeriodStarsWhenHigherThanHeat() {
        val s = story(id = "gh:trending:owner/repo", heat = 3.0, extra = 420.0)
        assertEquals(420.0, storySpeed(s), 0.0)
        val movers = topMovers(listOf(s), limit = 20)
        assertEquals(1, movers.size)
        assertEquals(420.0, movers.single().speed, 0.0)
    }

    @Test
    fun fasterStory_getsLargerShare() {
        val stories = listOf(
            story("hn:fast", title = "Fast", heat = 90.0),
            story("hn:slow", title = "Slow", heat = 10.0),
        )
        val movers = topMovers(stories, limit = 20)
        assertEquals(2, movers.size)
        assertTrue(movers[0].share > movers[1].share)
        assertEquals("hn:fast", movers[0].id)
    }
}
