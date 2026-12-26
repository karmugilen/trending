package app.karmugil.trending.data

import app.karmugil.trending.logic.GrowthSeries
import app.karmugil.trending.logic.Story
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** One "In the news" item from Wikipedia's featured feed. */
data class WorldNewsItem(
    val id: String,
    val headline: String,
    val url: String,
) {
    /** Map into a [Story] so SavedStore / SavedScreen can keep it. */
    fun toStory(nowSec: Long = 0L): Story = Story(
        id = id,
        title = headline,
        url = url,
        talk = url,
        score = 0.0,
        extra = 0.0,
        meta = "Wikipedia",
        blurb = "",
        t = nowSec,
        domain = "en.wikipedia.org",
    )
}

/** One "Most read" article with optional day-over-day views for a growth spark. */
data class WorldMostReadItem(
    val id: String,
    val title: String,
    val description: String,
    val url: String,
    val thumbnail: String,
    val views: Long,
    /** Daily view counts oldest → newest; used for GrowthSpark. */
    val viewHistory: List<Long>,
    /** True when the latest day has more views than the day before. */
    val rising: Boolean,
) {
    fun growthSeries(): GrowthSeries = viewsGrowthSeries(viewHistory)

    /** Map into a [Story] so SavedStore / SavedScreen can keep it. */
    fun toStory(nowSec: Long = 0L): Story = Story(
        id = id,
        title = title,
        url = url,
        talk = url,
        score = views.toDouble(),
        extra = 0.0,
        meta = "Wikipedia",
        blurb = description,
        t = nowSec,
        domain = "en.wikipedia.org",
        spark = viewHistory.map { it.toDouble() },
    )
}

/** Parsed Wikipedia featured feed for the World tab. */
data class WorldFeed(
    val news: List<WorldNewsItem>,
    val mostRead: List<WorldMostReadItem>,
    /** Unix seconds when this payload was fetched (or restored from cache). */
    val fetched: Long,
) {
    val isEmpty: Boolean get() = news.isEmpty() && mostRead.isEmpty()
}

/**
 * Fetch and parse Wikipedia's free featured feed (CC BY-SA).
 * Uses [FeedClient]'s User-Agent. Tries the Wikimedia API host first, then the
 * en.wikipedia.org REST fallback.
 */
object WorldFeedClient {
    private val dayFmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy/MM/dd").withZone(ZoneOffset.UTC)

    fun featuredUrls(nowSec: Long = System.currentTimeMillis() / 1000): List<String> {
        val day = dayFmt.format(Instant.ofEpochSecond(nowSec))
        return listOf(
            "https://api.wikimedia.org/feed/v1/wikipedia/en/featured/$day",
            "https://en.wikipedia.org/api/rest_v1/feed/featured/$day",
        )
    }

    suspend fun fetch(client: FeedClient, nowSec: Long = System.currentTimeMillis() / 1000): WorldFeed {
        var last: Exception? = null
        for (url in featuredUrls(nowSec)) {
            try {
                val body = client.fetch(url)
                return parse(body, nowSec)
            } catch (e: Exception) {
                last = e
            }
        }
        throw (last ?: IOException("Wikipedia featured feed unavailable"))
    }

    /** Fetch raw featured JSON (for disk cache) from the first host that answers. */
    suspend fun fetchRaw(client: FeedClient, nowSec: Long = System.currentTimeMillis() / 1000): String {
        var last: Exception? = null
        for (url in featuredUrls(nowSec)) {
            try {
                return client.fetch(url)
            } catch (e: Exception) {
                last = e
            }
        }
        throw (last ?: IOException("Wikipedia featured feed unavailable"))
    }

    /**
     * Parse a featured-feed JSON body. Tolerates missing sections so a partial
     * day still shows something.
     */
    fun parse(body: String, fetchedSec: Long): WorldFeed {
        val root = JSONObject(body)
        val news = parseNews(root.optJSONArray("news"))
        val mostRead = parseMostRead(root.optJSONObject("mostread")?.optJSONArray("articles"))
        return WorldFeed(news = news, mostRead = mostRead, fetched = fetchedSec)
    }

    /** Cache envelope: `{ "fetched": <sec>, "body": <featured json object or string> }`. */
    fun wrapForCache(feedJson: String, fetchedSec: Long): String =
        JSONObject()
            .put("fetched", fetchedSec)
            .put("body", feedJson)
            .toString()

    fun parseCached(raw: String): WorldFeed? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val fetched = root.optLong("fetched", 0L)
        if (fetched <= 0L) return null
        val body = when (val b = root.opt("body")) {
            is JSONObject -> b.toString()
            is String -> b
            else -> return null
        }
        return runCatching { parse(body, fetched) }.getOrNull()
    }

    private fun parseNews(arr: JSONArray?): List<WorldNewsItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<WorldNewsItem>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val headline = stripHtml(optText(item, "story")).ifBlank { continueLabel(item) }
            if (headline.isBlank()) continue
            val links = item.optJSONArray("links")
            val main = links?.optJSONObject(0)
            val url = pageUrl(main)
            if (url.isBlank()) continue
            val titleKey = main?.let { optText(it, "title") }.orEmpty().ifBlank { headline }
            val id = "world:news:$titleKey"
            out.add(WorldNewsItem(id = id, headline = headline, url = url))
        }
        return out
    }

    private fun continueLabel(item: JSONObject): String =
        item.optJSONArray("links")?.optJSONObject(0)?.let { displayTitle(it) }.orEmpty()

    private fun parseMostRead(arr: JSONArray?): List<WorldMostReadItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<WorldMostReadItem>(arr.length().coerceAtMost(40))
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            // Skip Main Page and other non-article namespaces when present.
            val ns = a.optJSONObject("namespace")?.optInt("id", 0) ?: 0
            if (ns != 0) continue
            val title = displayTitle(a).ifBlank { optText(a, "title") }
            if (title.isBlank() || title.equals("Main Page", ignoreCase = true)) continue
            val url = pageUrl(a)
            if (url.isBlank()) continue
            val views = a.optLong("views", 0L)
            val history = parseViewHistory(a.optJSONArray("view_history"))
            val rising = when {
                history.size >= 2 -> history.last() > history[history.lastIndex - 1]
                else -> false
            }
            val id = "world:read:" + optText(a, "title").ifBlank { title }
            out.add(
                WorldMostReadItem(
                    id = id,
                    title = title,
                    description = optText(a, "description").trim(),
                    url = url,
                    thumbnail = a.optJSONObject("thumbnail")?.let { optText(it, "source") }.orEmpty(),
                    views = views,
                    viewHistory = history,
                    rising = rising,
                ),
            )
        }
        return out
    }

    private fun parseViewHistory(arr: JSONArray?): List<Long> {
        if (arr == null) return emptyList()
        val out = ArrayList<Long>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(o.optLong("views", 0L))
        }
        return out
    }

    private fun displayTitle(obj: JSONObject): String {
        val raw = optText(obj, "displaytitle").ifBlank {
            obj.optJSONObject("titles")?.let { optText(it, "display") }.orEmpty()
        }.ifBlank { optText(obj, "normalizedtitle") }
            .ifBlank { optText(obj, "title").replace('_', ' ') }
        return stripHtml(raw)
    }

    private fun pageUrl(obj: JSONObject?): String {
        if (obj == null) return ""
        val desktop = obj.optJSONObject("content_urls")?.optJSONObject("desktop")?.let { optText(it, "page") }
        if (!desktop.isNullOrBlank()) return desktop
        val title = optText(obj, "title").ifBlank { return "" }
        return "https://en.wikipedia.org/wiki/" + title.replace(' ', '_')
    }

    private fun optText(obj: JSONObject, key: String): String =
        if (obj.isNull(key)) "" else obj.optString(key, "")
}

/** Strip tags/comments and decode a few common entities for card text. */
fun stripHtml(html: String): String {
    if (html.isBlank()) return ""
    var s = html
        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("<[^>]+>"), "")
    s = s.replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
    return s.replace(Regex("\\s+"), " ").trim()
}

/**
 * Turn absolute daily view counts into a [GrowthSeries] for GrowthSpark.
 * Cumulative = daily totals; rates = day-to-day change (floored at 0).
 */
fun viewsGrowthSeries(dailyViews: List<Long>): GrowthSeries {
    if (dailyViews.size < 2) return GrowthSeries.EMPTY
    val cumulative = dailyViews.map { it.toFloat().coerceAtLeast(0f) }
    val rates = List(cumulative.size) { i ->
        if (i == 0) cumulative[0]
        else (cumulative[i] - cumulative[i - 1]).coerceAtLeast(0f)
    }
    val positive = rates.filter { it > 0f }
    val median = if (positive.isEmpty()) 0f else {
        val sorted = positive.sorted()
        sorted[sorted.size / 2]
    }
    val threshold = when {
        median <= 0f -> (rates.maxOrNull() ?: 0f) * 0.7f
        else -> median * 1.65f
    }
    val spikeMask = rates.map { it >= threshold && it > 0f && threshold > 0f }
    val delta = (cumulative.last() - cumulative.first()).let { d ->
        if (d > 0f) d else cumulative.last().coerceAtLeast(0f)
    }
    return GrowthSeries(cumulative, rates, spikeMask, delta, measured = true)
}

