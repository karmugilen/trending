package app.karmugil.trending.session

import app.karmugil.trending.TrendingUi
import app.karmugil.trending.data.Settings
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * e7a43c1 wrote a whole TrendingUi snapshot back after ranking, so a tab or
 * filter change made during the Default work was overwritten.
 */
class RenderStateTest {
    private val window = BucketWindow(hours = 6, step = 3600, bars = 6, origin = 1_000L)

    private fun ui(
        feedId: FeedId = FeedId.HN,
        mode: Mode = Mode.HOT,
        hours: Int = 6,
        filter: Filter = Filter.ALL,
        query: String = "",
        seen: List<String> = emptyList(),
    ) = TrendingUi(
        feedId = feedId,
        mode = mode,
        hours = hours,
        seen = seen,
        loading = false,
        trouble = null,
        olderLoading = false,
        feed = null,
        window = window,
        nowSec = 2_000L,
        query = query,
        limit = 30,
        filter = filter,
        sinceLastLookSec = 0L,
    )

    @Test
    fun captureInputsChangeWhenTabChanges() {
        val s = Settings()
        val a = captureRankInputs(ui(feedId = FeedId.HN), s)
        val b = captureRankInputs(ui(feedId = FeedId.GITHUB), s)
        assertNotEquals(a, b)
    }

    @Test
    fun captureInputsChangeWhenFilterOrQueryChanges() {
        val s = Settings()
        val base = captureRankInputs(ui(), s)
        assertNotEquals(base, captureRankInputs(ui(filter = Filter.UNREAD), s))
        assertNotEquals(base, captureRankInputs(ui(query = "rust"), s))
        assertNotEquals(base, captureRankInputs(ui(seen = listOf("hn:1")), s))
    }

    @Test
    fun applyDerivedPreservesTabSeenAdvisoryAndPending() {
        val latest = ui(feedId = FeedId.GITHUB, hours = 24).copy(
            ghPendingUpdate = true,
            stackAdvisory = null,
            query = "keep-me",
            seen = listOf("gh:1"),
        )
        val derived = RankDerived(
            nowSec = 9_999L,
            window = window.copy(origin = 9_000L),
            loading = false,
            trouble = null,
            olderLoading = false,
            feed = null,
            worldFeed = null,
            ghRepoMeta = emptyMap(),
            ghPartialNote = "partial",
            clearGhPending = false,
            sinceLastLookCount = 3,
            spikesWordTrends = emptyList(),
            normalizedHours = 24,
        )
        val next = applyRankDerived(latest, derived)
        assertEquals(FeedId.GITHUB, next.feedId)
        assertEquals(listOf("gh:1"), next.seen)
        assertEquals("keep-me", next.query)
        assertTrue(next.ghPendingUpdate)
        assertNull(next.stackAdvisory)
        assertEquals(9_999L, next.nowSec)
        assertEquals(3, next.sinceLastLookCount)
        assertEquals("partial", next.ghPartialNote)
    }

    @Test
    fun clearGhPendingOnlyWhenRequested() {
        val latest = ui().copy(ghPendingUpdate = true)
        val cleared = applyRankDerived(
            latest,
            RankDerived(
                nowSec = 1L,
                window = window,
                loading = false,
                trouble = null,
                olderLoading = false,
                feed = null,
                worldFeed = null,
                ghRepoMeta = emptyMap(),
                ghPartialNote = null,
                clearGhPending = true,
                sinceLastLookCount = 0,
                spikesWordTrends = emptyList(),
            ),
        )
        assertEquals(false, cleared.ghPendingUpdate)
    }
}
