package app.karmugil.trending.session

import app.karmugil.trending.logic.Briefing
import app.karmugil.trending.logic.Story
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarSessionTest {
    private fun story(id: String) = Story(
        id = id, title = "t", url = "u", talk = "", score = 1.0, extra = 0.0,
        meta = "", blurb = "", t = 1L,
    )

    private fun briefing(ids: List<String> = listOf("hn:1", "hn:2")) = Briefing(
        periodStart = 100L,
        periodEnd = 200L,
        readTimeMins = 2,
        brokeOut = ids.take(1).map { story(it) },
        affectsYou = ids.drop(1).map { story(it) },
        crossSource = emptyList(),
        forYou = emptyList(),
        caughtUpCount = ids.size,
    )

    private class FakeClocks(
        var state: RadarClocks,
    ) : RadarClockStore {
        override fun read() = state
        override fun writeFeedVisit(nowSec: Long) {
            state = state.copy(lastFeedVisitSec = nowSec)
        }
        override fun writeCaughtUp(nowSec: Long) {
            state = state.copy(lastBriefingSeenSec = nowSec, lastFeedVisitSec = nowSec)
        }
    }

    @Test
    fun loadUsesOverrideOrLastBriefingClock() = runBlocking {
        var capturedSince = -1L
        val clocks = FakeClocks(
            RadarClocks(
                onboarded = true,
                lastFeedVisitSec = 50L,
                lastBriefingSeenSec = 40L,
                stackDependencies = emptyList(),
                interests = listOf("rust"),
                sensitivity = 1,
                ghOfficial = true,
            ),
        )
        val session = RadarSession(
            gateway = BriefingGateway { since, _, _, _, _, _, _ ->
                capturedSince = since
                briefing()
            },
            clocks = clocks,
            nowSec = { 1000L },
        )
        session.load()
        assertEquals(40L, capturedSince)
        session.load(overrideSinceSec = 77L)
        assertEquals(77L, capturedSince)
    }

    @Test
    fun planAndApplyCaughtUpAdvancesClocks() {
        val clocks = FakeClocks(
            RadarClocks(
                onboarded = true,
                lastFeedVisitSec = 10L,
                lastBriefingSeenSec = 10L,
                stackDependencies = emptyList(),
                interests = emptyList(),
                sensitivity = 1,
                ghOfficial = false,
            ),
        )
        val session = RadarSession(
            gateway = BriefingGateway { _, _, _, _, _, _, _ -> briefing() },
            clocks = clocks,
            nowSec = { 999L },
        )
        val plan = session.planCaughtUp(briefing(listOf("a", "b")))
        assertEquals(999L, plan.nowSec)
        assertEquals(listOf("b", "a"), plan.briefingIds) // affectsYou then brokeOut order in planCaughtUp
        session.applyCaughtUp(plan)
        assertEquals(999L, clocks.state.lastBriefingSeenSec)
        assertEquals(999L, clocks.state.lastFeedVisitSec)
    }

    @Test
    fun offerOnLaunchRespectsOnboardingAndItems() = runBlocking {
        val clocks = FakeClocks(
            RadarClocks(
                onboarded = false,
                lastFeedVisitSec = 100L,
                lastBriefingSeenSec = 0L,
                stackDependencies = emptyList(),
                interests = emptyList(),
                sensitivity = 1,
                ghOfficial = false,
            ),
        )
        val session = RadarSession(
            gateway = BriefingGateway { _, _, _, _, _, _, _ -> briefing() },
            clocks = clocks,
            nowSec = { 500L },
        )
        assertEquals(null to false, session.offerOnLaunch())

        clocks.state = clocks.state.copy(onboarded = true, lastFeedVisitSec = 0L)
        val emptySession = RadarSession(
            gateway = BriefingGateway { _, _, _, _, _, _, _ ->
                briefing(emptyList()).copy(
                    brokeOut = emptyList(),
                    affectsYou = emptyList(),
                    caughtUpCount = 0,
                )
            },
            clocks = clocks,
            nowSec = { 500L },
        )
        // still no prior visit
        val (_, openNoVisit) = emptySession.offerOnLaunch()
        assertFalse(openNoVisit)

        clocks.state = clocks.state.copy(lastFeedVisitSec = 200L)
        val ready = RadarSession(
            gateway = BriefingGateway { since, _, _, _, _, _, _ ->
                assertEquals(200L, since) // prefers feed visit
                briefing()
            },
            clocks = clocks,
            nowSec = { 500L },
        )
        val (b, open) = ready.offerOnLaunch()
        assertTrue(open)
        assertEquals(2, b!!.brokeOut.size + b.affectsYou.size)
    }

    @Test
    fun recordFeedVisitSkippedUntilOnboarded() {
        val clocks = FakeClocks(
            RadarClocks(
                onboarded = false,
                lastFeedVisitSec = 0L,
                lastBriefingSeenSec = 0L,
                stackDependencies = emptyList(),
                interests = emptyList(),
                sensitivity = 1,
                ghOfficial = false,
            ),
        )
        val session = RadarSession(
            gateway = BriefingGateway { _, _, _, _, _, _, _ -> briefing() },
            clocks = clocks,
            nowSec = { 42L },
        )
        session.recordFeedVisit()
        assertEquals(0L, clocks.state.lastFeedVisitSec)
        clocks.state = clocks.state.copy(onboarded = true)
        session.recordFeedVisit()
        assertEquals(42L, clocks.state.lastFeedVisitSec)
    }

    @Test
    fun loadAndOfferOnLaunchFilterMutedStories() = runBlocking {
        val aiStory = story("hn:ai").copy(title = "AI agent launch", domain = "hype.io")
        val rustStory = story("hn:rust").copy(title = "Rust 1.90", domain = "rust-lang.org")
        val raw = Briefing(
            periodStart = 100L,
            periodEnd = 200L,
            readTimeMins = 2,
            brokeOut = listOf(aiStory, rustStory),
            affectsYou = listOf(aiStory),
            crossSource = emptyList(),
            forYou = listOf(aiStory),
            caughtUpCount = 0,
        )
        val clocks = FakeClocks(
            RadarClocks(
                onboarded = true,
                lastFeedVisitSec = 150L,
                lastBriefingSeenSec = 100L,
                stackDependencies = emptyList(),
                interests = emptyList(),
                sensitivity = 1,
                ghOfficial = false,
                muted = listOf("ai"),
            ),
        )
        val session = RadarSession(
            gateway = BriefingGateway { _, _, _, _, _, _, _ -> raw },
            clocks = clocks,
            nowSec = { 500L },
        )

        val loaded = session.load()
        assertEquals(listOf(rustStory), loaded.brokeOut)
        assertTrue(loaded.affectsYou.isEmpty())
        assertTrue(loaded.forYou.isEmpty())

        // If every briefing story is muted, Radar does not pop open on launch.
        clocks.state = clocks.state.copy(muted = listOf("ai", "rust-lang.org"))
        val (filtered, open) = session.offerOnLaunch()
        assertFalse(open)
        assertTrue(filtered!!.brokeOut.isEmpty())
    }
}
