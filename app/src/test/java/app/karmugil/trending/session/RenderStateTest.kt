package app.karmugil.trending.session

import app.karmugil.trending.TrendingUi
import app.karmugil.trending.data.Settings
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.Feed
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

    /**
     * Regression for 77d9c29: renderNow(loading=false) seq is discarded when a
     * user tap starts bare render() before apply. Pending explicit clear must
     * still be merged into the newer bare resolve and clear the spinner.
     */
    @Test
    fun discardedClearIsPickedUpByNewerBareRender() {
        val gate = PendingStatusGate()
        var state = ui(loading = true)

        // 1. Download ends: explicit clear is submitted (deferred UI write).
        val clearVersion = gate.submit(loading = false, trouble = null, older = false)
        val seq5 = gate.resolve(
            loading = false,
            trouble = TroublePatch.Set(null),
            older = false,
        )
        assertEquals(clearVersion, seq5.version)
        assertEquals(false, seq5.loading)

        // 2. Seq 5 discarded before apply — do not clear pending.
        assertFalse(gate.peek().isIdle())

        // 3. User tap: bare render() with keep-null picks up pending clear.
        val seq6 = gate.resolve(
            loading = null,
            trouble = TroublePatch.Keep,
            older = null,
        )
        assertEquals(false, seq6.loading)
        assertEquals(TroublePatch.Set(null), seq6.trouble)
        assertEquals(false, seq6.older)

        state = applyRankDerived(
            state,
            derived(
                loading = seq6.loading,
                older = seq6.older,
                trouble = seq6.trouble,
            ),
        )
        gate.clearIfVersion(seq6.version)

        assertFalse(state.loading)
        assertNull(state.trouble)
        assertFalse(state.olderLoading)
        assertTrue(gate.peek().isIdle())
    }

    /**
     * A newer explicit trouble (or clear) replaces pending before the older
     * sequence applies; clearIfVersion of the old resolve must not wipe it.
     */
    @Test
    fun newerExplicitTroubleSupersedesPendingError() {
        val gate = PendingStatusGate()
        var state = ui(loading = true).copy(trouble = null)

        val oldVersion = gate.submit(loading = false, trouble = "Hacker News is down", older = false)
        val oldResolved = gate.resolve(
            loading = false,
            trouble = TroublePatch.Set("Hacker News is down"),
            older = false,
        )
        assertEquals(oldVersion, oldResolved.version)

        // Newer explicit status before the old seq applies.
        val newVersion = gate.submit(loading = false, trouble = null, older = false)
        assertTrue(newVersion > oldVersion)

        // Old seq tries to clear after discard — pending must stay.
        gate.clearIfVersion(oldResolved.version)
        assertFalse(gate.peek().isIdle())
        assertEquals(TroublePatch.Set(null), gate.peek().trouble)

        val newer = gate.resolve(
            loading = null,
            trouble = TroublePatch.Keep,
            older = null,
        )
        assertEquals(false, newer.loading)
        assertEquals(TroublePatch.Set(null), newer.trouble)

        state = applyRankDerived(
            state,
            derived(
                loading = newer.loading,
                older = newer.older,
                trouble = newer.trouble,
            ),
        )
        gate.clearIfVersion(newer.version)

        assertFalse(state.loading)
        assertNull(state.trouble)
        assertTrue(gate.peek().isIdle())
    }

    private fun feed(peak: Double) = Feed(
        hotBars = emptyList(),
        newBars = emptyList(),
        shown = emptyList(),
        peak = peak,
        peakHeat = 1.0,
        total = 0,
        fetched = 0,
        stale = false,
        hidden = 0,
        matching = 0,
        derived = false,
    )

    @Test
    fun openTab_neverShowsTheOtherTabsRows() {
        val carried = ui(feedId = FeedId.GITHUB).copy(feed = feed(peak = 1.0))

        val opened = openTab(carried, Settings(), last = null)

        assertNull(opened.feed)
        assertTrue("loading cards, not the first-load scene", opened.loading)
    }

    @Test
    fun openTab_showsItsOwnLastListDespiteReadMarksAndTheOtherTabsControls() {
        val own = feed(peak = 2.0)
        val last = rankedTabOf(ui(feedId = FeedId.GITHUB, mode = Mode.HOT).copy(feed = own), Settings())
        val carried = ui(feedId = FeedId.GITHUB, mode = Mode.NEW, seen = listOf("gh:1")).copy(feed = feed(peak = 1.0))

        val opened = openTab(carried, Settings(), last)

        assertEquals(own, opened.feed)
        assertFalse(opened.loading)
    }

    @Test
    fun openTab_dropsALastListRankedForOtherFilters() {
        val last = rankedTabOf(ui(feedId = FeedId.GITHUB).copy(feed = feed(peak = 2.0)), Settings())

        assertNull(openTab(ui(feedId = FeedId.GITHUB).copy(ghMinForks = 10), Settings(), last).feed)
        assertNull(openTab(ui(feedId = FeedId.GITHUB), Settings(muted = listOf("spam")), last).feed)
    }
}
