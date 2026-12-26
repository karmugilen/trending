package app.karmugil.trending.session

import app.karmugil.trending.TrendingUi
import app.karmugil.trending.data.Settings
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        loading: Boolean = false,
    ) = TrendingUi(
        feedId = feedId,
        mode = mode,
        hours = hours,
        seen = seen,
        loading = loading,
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

    private fun derived(
        loading: Boolean? = null,
        trouble: TroublePatch = TroublePatch.Keep,
        older: Boolean? = null,
        clearGhPending: Boolean = false,
    ) = RankDerived(
        nowSec = 9_999L,
        window = window.copy(origin = 9_000L),
        loading = loading,
        trouble = trouble,
        olderLoading = older,
        feed = null,
        worldFeed = null,
        ghRepoMeta = emptyMap(),
        ghPartialNote = null,
        clearGhPending = clearGhPending,
        sinceLastLookCount = 0,
        spikesWordTrends = emptyList(),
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
        val next = applyRankDerived(
            latest,
            derived().copy(
                ghPartialNote = "partial",
                sinceLastLookCount = 3,
                normalizedHours = 24,
            ),
        )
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
        val cleared = applyRankDerived(latest, derived(clearGhPending = true))
        assertEquals(false, cleared.ghPendingUpdate)
    }

    /**
     * Order that stuck the spinner on 0c32be3: renderNow(loading=false) then a
     * bare render() that had snapshotted loading=true. Loading false is applied
     * with the ranked result; keep-null on bare render() leaves it off.
     */
    @Test
    fun renderNowFalseThenBareRenderKeepsSpinnerOff() {
        var state = ui(loading = true)
        // Deferred clear: ranked apply writes loading=false with the result.
        state = applyRankDerived(
            state,
            derived(loading = false, older = false, trouble = TroublePatch.Set(null)),
        )
        assertFalse(state.loading)
        // Bare render() ranks with keep-null flags and must not revive loading.
        state = applyRankDerived(state, derived(loading = null, older = null, trouble = TroublePatch.Keep))
        assertFalse(state.loading)
        assertNull(state.trouble)
        assertFalse(state.olderLoading)
    }

    @Test
    fun raisingLoadingWritesImmediatelyWhileClearWaitsForRank() {
        var state = ui(loading = false)
        state = applyStatusFlags(
            state,
            loading = true,
            trouble = TroublePatch.Set(null),
            older = null,
        )
        assertTrue(state.loading)
        // Clearing is not written via applyStatusFlags alone in the no-flash path;
        // ranked apply sets loading=false together with the feed.
        state = applyRankDerived(state, derived(loading = false))
        assertFalse(state.loading)
    }

    @Test
    fun explicitTroubleSetClearsOrSetsMessage() {
        val withMsg = applyRankDerived(
            ui().copy(trouble = "old"),
            derived(trouble = TroublePatch.Set("new")),
        )
        assertEquals("new", withMsg.trouble)
        val cleared = applyRankDerived(withMsg, derived(trouble = TroublePatch.Set(null)))
        assertNull(cleared.trouble)
        val kept = applyRankDerived(withMsg, derived(trouble = TroublePatch.Keep))
        assertEquals("new", kept.trouble)
    }
}
