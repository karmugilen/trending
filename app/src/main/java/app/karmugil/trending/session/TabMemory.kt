package app.karmugil.trending.session

import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.SpikesSource
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.normalizeHours
import org.json.JSONObject

/**
 * Per-tab controls remembered across switches and restarts.
 * Depth for FeedSession tab memory; pure JSON seam (unit-tested).
 */
data class TabMemory(
    val hours: Int,
    val mode: Mode,
    val filter: Filter,
    val topic: String,
    val lang: String,
    val spikesView: SpikesView = SpikesView.STORIES,
    val spikesCreatedWithin: Int = 24,
    val spikesSource: SpikesSource = SpikesSource.ALL,
)

/** Encode / decode the Settings `tabs` JSON blob. */
object TabMemoryStore {
    fun write(tabs: Map<String, TabMemory>): String {
        val root = JSONObject()
        for ((key, t) in tabs) {
            root.put(
                key,
                JSONObject()
                    .put("hours", t.hours)
                    .put("mode", t.mode.key)
                    .put("filter", t.filter.key)
                    .put("lang", t.lang)
                    .put("spikesView", t.spikesView.name)
                    .put("spikesCreatedWithin", t.spikesCreatedWithin)
                    .put("spikesSource", t.spikesSource.name),
            )
        }
        return root.toString()
    }

    /** Topic is left out on purpose: topics change hour to hour. */
    fun read(json: String): HashMap<String, TabMemory> {
        val out = HashMap<String, TabMemory>()
        if (json.isBlank()) return out
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return out
        for (key in root.keys()) {
            val o = root.optJSONObject(key) ?: continue
            out[key] = TabMemory(
                hours = normalizeHours(o.optInt("hours", 6)),
                mode = Mode.from(o.optString("mode")),
                filter = Filter.entries.firstOrNull { it.key == o.optString("filter") } ?: Filter.ALL,
                topic = "",
                lang = o.optString("lang"),
                spikesView = SpikesView.entries.firstOrNull { it.name == o.optString("spikesView") }
                    ?: SpikesView.STORIES,
                spikesCreatedWithin = Slots.spikesCreatedWithin(o.optInt("spikesCreatedWithin", 24)),
                spikesSource = SpikesSource.entries.firstOrNull { it.name == o.optString("spikesSource") }
                    ?: SpikesSource.ALL,
            )
        }
        return out
    }

    fun normalizeTabHours(ghOfficial: Boolean, hours: Int): Int {
        val normalized = normalizeHours(hours)
        return if (ghOfficial && normalized == 12) 1 else normalized
    }

    fun normalizeTabFilter(ghOfficial: Boolean, filter: Filter): Filter =
        if (ghOfficial && (filter == Filter.SECURITY || filter == Filter.RISING)) Filter.ALL
        else filter
}
