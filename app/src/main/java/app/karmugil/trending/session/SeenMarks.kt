package app.karmugil.trending.session

/**
 * Seen / unread mark mutations — depth for the mark-seen seam.
 *
 * Locality: list rules live here; the ViewModel adapter persists and re-renders.
 * Leverage: Radar catch-up and the feed screen share one mark interface.
 */
interface SeenMarks {
    /** Prepend [id] when new; null means already marked (no-op). Caps at [max]. */
    fun markSeen(current: List<String>, id: String, max: Int = 200): List<String>?

    fun markUnseen(current: List<String>, id: String): List<String>

    /** Empty next list; returns the previous marks for undo. */
    fun clear(current: List<String>): Pair<List<String>, List<String>>

    fun restore(marks: List<String>): List<String> = marks

    /** Merge briefing story ids to the front of seen (Radar catch-up). */
    fun mergeBriefingIds(
        current: List<String>,
        briefingIds: List<String>,
        max: Int = 300,
    ): List<String>
}

/** Default seen-mark rules used by [TrendingViewModel]. */
object DefaultSeenMarks : SeenMarks {
    override fun markSeen(current: List<String>, id: String, max: Int): List<String>? {
        if (id.isEmpty() || id in current) return null
        return (listOf(id) + current).take(max)
    }

    override fun markUnseen(current: List<String>, id: String): List<String> =
        current - id

    override fun clear(current: List<String>): Pair<List<String>, List<String>> =
        current to emptyList()

    override fun mergeBriefingIds(
        current: List<String>,
        briefingIds: List<String>,
        max: Int,
    ): List<String> {
        if (briefingIds.isEmpty()) return current
        return (briefingIds + current).distinct().take(max)
    }
}
