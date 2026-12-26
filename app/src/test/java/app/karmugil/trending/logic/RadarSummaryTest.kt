package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class RadarSummaryTest {
    private fun story(id: String) = Story(
        id = id, title = "t", url = "u", talk = "", score = 10.0, extra = 0.0,
        meta = "", blurb = "", t = 1L,
    )

    @Test
    fun uniqueStoriesAndUnreadCountDeduplicateAcrossSections() {
        val s1 = story("hn:1")
        val s2 = story("hn:2")
        val s3 = story("gh:3")
        val briefing = Briefing(
            periodStart = 100L,
            periodEnd = 200L,
            readTimeMins = 2,
            affectsYou = listOf(s1),
            brokeOut = listOf(s1, s2),
            crossSource = listOf(s3),
            forYou = listOf(s2, s3),
            caughtUpCount = 3,
        )

        assertEquals(listOf("hn:1", "hn:2", "gh:3"), briefingUniqueStories(briefing).map { it.id })
        assertEquals(3, briefingUnreadCount(briefing, emptySet()))
        assertEquals(1, briefingUnreadCount(briefing, setOf("hn:1", "gh:3")))
        assertEquals(0, briefingUnreadCount(null, emptySet()))
    }

    @Test
    fun radarHeadline_formatsMorningYesterdayAndCounts() {
        val utc = ZoneOffset.UTC
        val morning = LocalDateTime.of(2026, 12, 26, 8, 30).toEpochSecond(utc)
        val afternoon = LocalDateTime.of(2026, 12, 26, 15, 0).toEpochSecond(utc)
        val yesterday = LocalDateTime.of(2026, 12, 25, 18, 0).toEpochSecond(utc)

        assertEquals("All caught up", radarHeadline(0, morning, afternoon, utc))
        assertEquals("9 things since this morning", radarHeadline(9, morning, afternoon, utc))
        assertEquals("1 thing since yesterday", radarHeadline(1, yesterday, afternoon, utc))
        assertEquals("4 things since you last looked", radarHeadline(4, 0L, afternoon, utc))
    }
}
