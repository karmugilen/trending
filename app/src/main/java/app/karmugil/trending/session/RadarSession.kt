package app.karmugil.trending.session

import app.karmugil.trending.logic.Briefing
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.briefingItemCount
import app.karmugil.trending.logic.briefingSinceSec
import app.karmugil.trending.logic.filterBriefing
import app.karmugil.trending.logic.shouldOpenRadarOnLaunch

/**
 * Radar “since you last looked” session — depth for briefing load, catch-up,
 * and last-looked clocks.
 *
 * Interface: [BriefingGateway] + [RadarClocks] keep Android/Rust at the adapter
 * edge so this module unit-tests through fakes. Leverage: launch offer and the
 * toolbar Radar path share one load/caught-up seam.
 */

/** Snapshot of Settings clocks Radar reads. */
data class RadarClocks(
    val onboarded: Boolean,
    val lastFeedVisitSec: Long,
    val lastBriefingSeenSec: Long,
    val stackDependencies: List<String>,
    val interests: List<String>,
    val sensitivity: Int,
    val ghOfficial: Boolean,
    val muted: List<String> = emptyList(),
)

/** Builds a briefing from slots + interests (Rust core in production). */
fun interface BriefingGateway {
    suspend fun load(
        sinceSec: Long,
        nowSec: Long,
        hnSlot: String,
        ghSlot: String,
        stackDependencies: List<String>,
        interests: List<String>,
        sensitivity: Int,
    ): Briefing
}

/** Persists Radar clocks (Settings adapter). */
interface RadarClockStore {
    fun read(): RadarClocks
    fun writeFeedVisit(nowSec: Long)
    fun writeCaughtUp(nowSec: Long)
}

/** Result of marking Radar caught up: clocks + story ids to mark seen. */
data class RadarCaughtUp(
    val nowSec: Long,
    val briefingIds: List<String>,
)

/**
 * Deep Radar module. Callers adapt [briefing] onto a StateFlow and wire
 * [SeenMarks] for catch-up ids.
 */
class RadarSession(
    private val gateway: BriefingGateway,
    private val clocks: RadarClockStore,
    private val nowSec: () -> Long = { System.currentTimeMillis() / 1000L },
) {
    /** Load briefing for [overrideSinceSec], or last catch-up clock. */
    suspend fun load(overrideSinceSec: Long? = null): Briefing {
        val s = clocks.read()
        val now = nowSec()
        val since = overrideSinceSec ?: s.lastBriefingSeenSec
        val hnSlot = Slots.key(Source.HN, 24)
        val ghSlot = Slots.key(Source.GH, 24, s.ghOfficial)
        val raw = gateway.load(
            sinceSec = since,
            nowSec = now,
            hnSlot = hnSlot,
            ghSlot = ghSlot,
            stackDependencies = s.stackDependencies,
            interests = s.interests,
            sensitivity = s.sensitivity,
        )
        return filterBriefing(raw, s.muted)
    }

    /**
     * Plan catch-up: advance clocks and collect actionable briefing ids.
     * Caller persists clocks via [applyCaughtUp] and merges ids with [SeenMarks].
     */
    fun planCaughtUp(briefing: Briefing?): RadarCaughtUp {
        val now = nowSec()
        val ids = briefing?.let { b ->
            (b.affectsYou + b.brokeOut + b.crossSource + b.forYou).map { it.id }
        } ?: emptyList()
        return RadarCaughtUp(nowSec = now, briefingIds = ids)
    }

    fun applyCaughtUp(plan: RadarCaughtUp) {
        clocks.writeCaughtUp(plan.nowSec)
    }

    /**
     * Load briefing for launch and decide whether Radar should open first.
     * Returns the briefing (or null on failure) and the open-Radar decision.
     */
    suspend fun offerOnLaunch(): Pair<Briefing?, Boolean> {
        val s = clocks.read()
        if (!s.onboarded) return null to false
        val now = nowSec()
        val since = briefingSinceSec(s.lastFeedVisitSec, s.lastBriefingSeenSec)
        val hnSlot = Slots.key(Source.HN, 24)
        val ghSlot = Slots.key(Source.GH, 24, s.ghOfficial)
        return try {
            val raw = gateway.load(
                sinceSec = since,
                nowSec = now,
                hnSlot = hnSlot,
                ghSlot = ghSlot,
                stackDependencies = s.stackDependencies,
                interests = s.interests,
                sensitivity = s.sensitivity,
            )
            val result = filterBriefing(raw, s.muted)
            val open = shouldOpenRadarOnLaunch(
                onboarded = s.onboarded,
                lastFeedVisitSec = s.lastFeedVisitSec,
                itemCount = briefingItemCount(result),
            )
            result to open
        } catch (_: Exception) {
            null to false
        }
    }

    /** Persist “last looked” when the user leaves the feed / app. */
    fun recordFeedVisit() {
        val s = clocks.read()
        if (!s.onboarded) return
        clocks.writeFeedVisit(nowSec())
    }

    companion object {
        /** Story ids from a briefing used when catching up. */
        fun briefingStoryIds(briefing: Briefing): List<String> =
            (briefing.affectsYou + briefing.brokeOut + briefing.crossSource + briefing.forYou)
                .map { it.id }
    }
}
