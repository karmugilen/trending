package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BriefingHomeTest {
    private fun briefing(
        broke: Int = 0,
        affects: Int = 0,
        cross: Int = 0,
        forYou: Int = 0,
    ): Briefing {
        fun stories(n: Int) = List(n) { i ->
            Story(
                id = "hn:$i", title = "t$i", url = "u", talk = "", score = 1.0, extra = 0.0,
                meta = "", blurb = "", t = 1L,
            )
        }
        return Briefing(
            periodStart = 100L,
            periodEnd = 200L,
            readTimeMins = 2,
            brokeOut = stories(broke),
            affectsYou = stories(affects),
            crossSource = stories(cross),
            forYou = stories(forYou),
            caughtUpCount = broke + affects + cross + forYou,
        )
    }

    @Test
    fun itemCountSumsSections() {
        assertEquals(0, briefingItemCount(briefing()))
        assertEquals(5, briefingItemCount(briefing(broke = 2, affects = 1, cross = 1, forYou = 1)))
    }

    @Test
    fun openRadarNeedsOnboardVisitAndItems() {
        assertFalse(shouldOpenRadarOnLaunch(onboarded = false, lastFeedVisitSec = 100L, itemCount = 3))
        assertFalse(shouldOpenRadarOnLaunch(onboarded = true, lastFeedVisitSec = 0L, itemCount = 3))
        assertFalse(shouldOpenRadarOnLaunch(onboarded = true, lastFeedVisitSec = 100L, itemCount = 0))
        assertTrue(shouldOpenRadarOnLaunch(onboarded = true, lastFeedVisitSec = 100L, itemCount = 2))
    }

    @Test
    fun sincePrefersFeedVisit() {
        assertEquals(50L, briefingSinceSec(lastFeedVisitSec = 50L, lastBriefingSeenSec = 10L))
        assertEquals(10L, briefingSinceSec(lastFeedVisitSec = 0L, lastBriefingSeenSec = 10L))
        assertEquals(0L, briefingSinceSec(lastFeedVisitSec = 0L, lastBriefingSeenSec = 0L))
    }
}
