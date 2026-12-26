package app.karmugil.trending.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Merges on-disk snapshot history with samples already in the Rust core so an
 * import after a partial ingest does not drop either side.
 *
 * Rust [TrendingCore.importHistory] replaces each id's vector wholesale, so
 * Kotlin must union samples first. On the same timestamp, [live] wins.
 */
object HistoryMerge {
    data class Point(val t: Long, val score: Double, val extra: Double = 0.0)

    fun mergeJson(disk: String, live: String): String {
        val diskMap = parse(disk)
        val liveMap = parse(live)
        if (diskMap.isEmpty() && liveMap.isEmpty()) return "{}"
        val ids = LinkedHashSet<String>().apply {
            addAll(diskMap.keys)
            addAll(liveMap.keys)
        }
        val root = JSONObject()
        for (id in ids) {
            val merged = mergePoints(diskMap[id].orEmpty(), liveMap[id].orEmpty())
            if (merged.isEmpty()) continue
            val arr = JSONArray()
            for (p in merged) {
                arr.put(
                    JSONObject()
                        .put("t", p.t)
                        .put("score", p.score)
                        .put("extra", p.extra),
                )
            }
            root.put(id, arr)
        }
        return if (root.length() == 0) "{}" else root.toString()
    }

    /** Union by timestamp; [live] overwrites [disk] on the same [Point.t]. */
    fun mergePoints(disk: List<Point>, live: List<Point>): List<Point> {
        if (disk.isEmpty()) return live.sortedBy { it.t }
        if (live.isEmpty()) return disk.sortedBy { it.t }
        val byT = LinkedHashMap<Long, Point>()
        for (p in disk) {
            if (p.t > 0L) byT[p.t] = p
        }
        for (p in live) {
            if (p.t > 0L) byT[p.t] = p
        }
        return byT.values.sortedBy { it.t }
    }

    /** Saves are only safe after a successful restore in this process. */
    fun canSave(restored: Boolean): Boolean = restored

    /**
     * Whether [FeedCache.restoreHistory] may set the restored flag.
     * Live export failure or a failed non-empty import must leave it false;
     * an empty merge (first run / empty table) is success.
     */
    fun restoreSucceeded(liveExportFailed: Boolean, importFailed: Boolean): Boolean =
        !liveExportFailed && !importFailed

    fun parse(json: String): Map<String, List<Point>> {
        if (json.isBlank() || json == "{}") return emptyMap()
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            return emptyMap()
        }
        val out = LinkedHashMap<String, List<Point>>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val arr = root.optJSONArray(id) ?: continue
            val points = ArrayList<Point>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optLong("t", 0L)
                if (t <= 0L) continue
                points.add(
                    Point(
                        t = t,
                        score = o.optDouble("score", 0.0),
                        extra = o.optDouble("extra", 0.0),
                    ),
                )
            }
            if (points.isNotEmpty()) out[id] = points
        }
        return out
    }
}
