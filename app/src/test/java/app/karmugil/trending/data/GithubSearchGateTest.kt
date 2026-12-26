package app.karmugil.trending.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GithubSearchGateTest {
    private val patience = GithubSearchGate.UI_PATIENCE_MS

    @Test
    fun emptyWindowGoesImmediately() {
        assertEquals(GithubPace.Go, githubSearchPace(1_000L, emptyList(), blockedUntilMs = 0L))
    }

    @Test
    fun firstTwoCallsAreAFreeBurst() {
        val one = githubSearchPace(10_000L, listOf(9_000L), blockedUntilMs = 0L)
        assertEquals(GithubPace.Go, one)
    }

    @Test
    fun thirdCallWaitsOutTheGap() {
        val decision = githubSearchPace(
            nowMs = 10_000L,
            starts = listOf(1_000L, 8_000L),
            blockedUntilMs = 0L,
        )
        assertEquals(GithubPace.Wait(4_000L), decision)
    }

    @Test
    fun thirdCallGoesOnceTheGapHasPassed() {
        val decision = githubSearchPace(
            nowMs = 20_000L,
            starts = listOf(1_000L, 8_000L),
            blockedUntilMs = 0L,
        )
        assertEquals(GithubPace.Go, decision)
    }

    @Test
    fun fullWindowStopsWhenTheResetIsLongerThanTheScreenShouldWait() {
        val starts = (0 until 8).map { it * 1_000L }
        val decision = githubSearchPace(nowMs = 20_000L, starts = starts, blockedUntilMs = 0L)
        assertEquals(GithubPace.Stop(40L), decision)
    }

    @Test
    fun fullWindowWaitsWhenASlotFreesSoon() {
        val starts = (0 until 8).map { 50_000L + it * 100L }
        val decision = githubSearchPace(nowMs = 100_000L, starts = starts, blockedUntilMs = 0L)
        // Oldest call (50s) leaves the 60s window in 10s.
        assertEquals(GithubPace.Wait(10_000L), decision)
    }

    @Test
    fun longPauseFailsFastInsteadOfBlockingTheScreen() {
        val decision = githubSearchPace(
            nowMs = 1_000L,
            starts = emptyList(),
            blockedUntilMs = 1_000L + 60_000L,
            patienceMs = patience,
        )
        assertTrue(decision is GithubPace.Stop)
        assertEquals(60L, (decision as GithubPace.Stop).retryAfterSec)
    }

    @Test
    fun shortPauseStillWaits() {
        val decision = githubSearchPace(
            nowMs = 5_000L,
            starts = emptyList(),
            blockedUntilMs = 9_000L,
            patienceMs = patience,
        )
        assertEquals(GithubPace.Wait(4_000L), decision)
    }
}
