package app.karmugil.trending.logic

import app.karmugil.trending.core.TrendingCore
import java.time.Instant
import java.time.ZoneId

/** Unique stories in a [Briefing], preserving section priority order. */
fun briefingUniqueStories(briefing: Briefing): List<Story> {
    val seen = LinkedHashMap<String, Story>()
    fun addAll(list: List<Story>) {
        for (story in list) {
            if (story.id !in seen) seen[story.id] = story
        }
    }
    addAll(briefing.affectsYou)
    addAll(briefing.brokeOut)
    addAll(briefing.crossSource)
    addAll(briefing.forYou)
    return seen.values.toList()
}

/** Count of unique unread stories in [briefing] (used for the Radar nav badge). */
fun briefingUnreadCount(briefing: Briefing?, seen: Set<String>): Int {
    if (briefing == null) return 0
    return briefingUniqueStories(briefing).count { it.id !in seen }
}

/** Human-friendly "since ..." phrase for the Radar header. */
fun radarSincePhrase(
    periodStart: Long,
    nowSec: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (periodStart <= 0L) return "you last looked"
    val diff = (nowSec - periodStart).coerceAtLeast(0L)
    if (diff < 120L) return "just now"

    val startZdt = Instant.ofEpochSecond(periodStart).atZone(zoneId)
    val nowZdt = Instant.ofEpochSecond(nowSec).atZone(zoneId)
    val startDate = startZdt.toLocalDate()
    val nowDate = nowZdt.toLocalDate()

    if (startDate == nowDate) {
        if (startZdt.hour in 5..11 && nowZdt.hour >= 12) {
            return "this morning"
        }
        val ago = TrendingCore.fmtAgo(periodStart, nowSec)
        return if (ago == "now") "just now" else "$ago ago"
    }
    if (startDate == nowDate.minusDays(1)) {
        return "yesterday"
    }
    val ago = TrendingCore.fmtAgo(periodStart, nowSec)
    return if (ago == "now") "just now" else "$ago ago"
}

/** One-line Radar header summary, e.g. "9 things since this morning". */
fun radarHeadline(
    itemCount: Int,
    periodStart: Long,
    nowSec: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (itemCount <= 0) return "All caught up"
    val noun = if (itemCount == 1) "thing" else "things"
    return "$itemCount $noun since ${radarSincePhrase(periodStart, nowSec, zoneId)}"
}
