package app.karmugil.trending.session

import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.normalizeHours
import app.karmugil.trending.logic.normalizeMinForks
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
    val ghSource: GitHubSourceFilter = GitHubSourceFilter.ALL,
    val ghSort: GitHubSort = GitHubSort.RANKED,
    val ghMinForks: Int = 0,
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
                    .put("ghSource", t.ghSource.key)
                    .put("ghSort", t.ghSort.key)
                    .put("ghMinForks", t.ghMinForks),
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
                ghSource = GitHubSourceFilter.from(o.optString("ghSource")),
                ghSort = GitHubSort.from(o.optString("ghSort")),
                ghMinForks = normalizeMinForks(o.optInt("ghMinForks", 0)),
            )
        }
        return out
    }

    fun normalizeTabHours(isGithub: Boolean, hours: Int): Int {
        val normalized = normalizeHours(hours)
        return if (isGithub && normalized == 12) 1 else normalized
    }

    fun normalizeTabFilter(isGithub: Boolean, filter: Filter): Filter =
        if (isGithub && (filter == Filter.SECURITY || filter == Filter.RISING)) Filter.ALL
        else filter
}
