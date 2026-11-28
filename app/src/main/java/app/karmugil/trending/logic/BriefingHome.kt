package app.karmugil.trending.logic

/**
 * Pure helpers for the "since you last looked" Radar home offer.
 * Unit-tested in [BriefingHomeTest].
 */

/** Actionable rows in a briefing (stack, breakouts, cross-source, interests). */
fun briefingItemCount(briefing: Briefing): Int =
    briefing.brokeOut.size +
        briefing.affectsYou.size +
        briefing.crossSource.size +
        briefing.forYou.size

/**
 * Whether to open Radar on launch instead of the remembered feed tab.
 *
 * Requires onboarding done, at least one actionable briefing item, and a prior
 * visit timestamp (so a brand-new session after install stays on the feed).
 */
fun shouldOpenRadarOnLaunch(
    onboarded: Boolean,
    lastFeedVisitSec: Long,
    itemCount: Int,
): Boolean = onboarded && lastFeedVisitSec > 0L && itemCount > 0

/**
 * Unix seconds to pass as the briefing "since" anchor.
 * Prefers the last time the user left the feed; falls back to last briefing catch-up.
 */
fun briefingSinceSec(lastFeedVisitSec: Long, lastBriefingSeenSec: Long): Long = when {
    lastFeedVisitSec > 0L -> lastFeedVisitSec
    lastBriefingSeenSec > 0L -> lastBriefingSeenSec
    else -> 0L
}
