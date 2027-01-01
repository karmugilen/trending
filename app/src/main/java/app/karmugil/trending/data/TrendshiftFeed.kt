package app.karmugil.trending.data

import app.karmugil.trending.logic.Counts
import app.karmugil.trending.logic.Feed
import app.karmugil.trending.logic.Story
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant

/**
 * Daily / weekly / monthly repository engagements from
 * [trendshift.io](https://trendshift.io/).
 *
 * Trendshift is a Next.js app; the ranked list is embedded in the HTML flight
 * payload as `initialData`. We parse that on device — no Trendshift API key.
 *
 * Period pages:
 * - Daily → `https://trendshift.io/` (nav label "Daily")
 * - Weekly → `https://trendshift.io/weekly`
 * - Monthly → `https://trendshift.io/monthly`
 */
enum class TrendshiftPeriod(
    /** Matches Trending Today / This week / This month chip hours. */
    val hours: Int,
    val label: String,
    val path: String,
) {
    DAILY(1, "Daily", "/"),
    WEEKLY(6, "Weekly", "/weekly"),
    MONTHLY(24, "Monthly", "/monthly");

    val url: String
        get() = if (path == "/") "https://trendshift.io/" else "https://trendshift.io$path"

    companion object {
        fun fromHours(hours: Int): TrendshiftPeriod = when (hours) {
            24 -> MONTHLY
            6 -> WEEKLY
            else -> DAILY
        }

        /** Official-style windows only (no 12h). */
        fun normalizeHours(hours: Int): Int = fromHours(hours).hours
    }
}

object TrendshiftFeedClient {
    fun cacheSlot(hours: Int = TrendshiftPeriod.DAILY.hours): String =
        "ui:trendshift:${TrendshiftPeriod.fromHours(hours).hours}"

    fun allCacheSlots(): List<String> =
        TrendshiftPeriod.entries.map { cacheSlot(it.hours) }

    suspend fun fetchRaw(client: FeedClient, hours: Int = TrendshiftPeriod.DAILY.hours): String {
        val period = TrendshiftPeriod.fromHours(hours)
        return try {
            client.fetch(period.url)
        } catch (first: Exception) {
            // Monthly used to live at /repository-engagements — keep as fallback.
            if (period == TrendshiftPeriod.MONTHLY) {
                try {
                    return client.fetch("https://trendshift.io/repository-engagements")
                } catch (_: Exception) {
                    throw first
                }
            }
            throw first
        }
    }

    /**
     * Parse the engagements list out of Trendshift HTML (or a fragment that
     * still contains the escaped `initialData` array).
     */
    fun parse(
        html: String,
        fetchedSec: Long,
        hours: Int = TrendshiftPeriod.DAILY.hours,
    ): Feed {
        val period = TrendshiftPeriod.fromHours(hours)
        val items = extractInitialData(html)
            ?: throw IOException("Trendshift page had no engagement list")
        if (items.length() == 0) {
            throw IOException("Trendshift engagement list was empty")
        }
        val stories = ArrayList<Story>(items.length())
        var peak = 1.0
        var peakHeat = 1.0
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val fullName = optText(obj, "full_name").trim()
            if (fullName.isEmpty() || !fullName.contains('/')) continue
            val stars = obj.optDouble("repository_stars", 0.0).let { if (it.isFinite() && it > 0.0) it else 0.0 }
            val gained = obj.optDouble("repository_stars_gained", 0.0).let { if (it.isFinite() && it > 0.0) it else 0.0 }
            val forksGained = obj.optDouble("repository_forks_gained", 0.0).let { if (it.isFinite() && it > 0.0) it else 0.0 }
            val forks = obj.optDouble("repository_forks", Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
            // Trendshift-style: star gains dominate; forks add a light second signal.
            val heat = when {
                gained > 0.0 -> gained + forksGained * 0.35
                else -> obj.optDouble("score", stars)
            }
            val repoId = obj.optLong("repository_id", 0L)
            val id = if (repoId > 0L) {
                "ts:${period.hours}:$repoId"
            } else {
                "ts:${period.hours}:${fullName.replace('/', '_')}"
            }
            val url = "https://github.com/$fullName"
            val created = parseGithubTime(optText(obj, "repository_created_at"))
            val lang = optText(obj, "repository_language")
                .ifBlank { optText(obj, "language") }
            val tags = obj.optJSONArray("tags")
            val tagLabel = buildString {
                if (tags != null) {
                    for (t in 0 until tags.length().coerceAtMost(3)) {
                        val name = tags.optJSONObject(t)?.let { optText(it, "display_name") }.orEmpty()
                        if (name.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append(name)
                        }
                    }
                }
            }
            val blurb = optText(obj, "repository_description").trim()
            val story = Story(
                id = id,
                title = fullName,
                url = url,
                talk = url,
                score = stars,
                extra = gained,
                meta = lang,
                blurb = if (tagLabel.isEmpty()) blurb else {
                    if (blurb.isEmpty()) tagLabel else "$blurb\n$tagLabel"
                },
                t = created,
                heat = heat,
                domain = "trendshift.io",
                createdAt = created,
                forks = forks,
            )
            stories.add(story)
            peak = maxOf(peak, stars)
            peakHeat = maxOf(peakHeat, heat)
        }
        if (stories.isEmpty()) {
            throw IOException("Trendshift engagement list had no repos")
        }
        val whenLabel = periodWhenLabel(items.optJSONObject(0), period)
        return Feed(
            hotBars = emptyList(),
            newBars = emptyList(),
            shown = stories,
            peak = peak,
            peakHeat = peakHeat,
            total = stories.size.toLong(),
            fetched = fetchedSec,
            stale = false,
            hidden = 0,
            matching = stories.size,
            derived = false,
            topics = emptyList(),
            langs = emptyList(),
            counts = Counts(),
            notice = "${period.label} engagements from trendshift.io · $whenLabel",
        )
    }

    fun wrapForCache(html: String, fetchedSec: Long, hours: Int): String =
        JSONObject()
            .put("fetched", fetchedSec)
            .put("hours", TrendshiftPeriod.fromHours(hours).hours)
            .put("body", html)
            .toString()

    fun parseCached(raw: String, hours: Int = TrendshiftPeriod.DAILY.hours): Feed? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val fetched = root.optLong("fetched", 0L)
        if (fetched <= 0L) return null
        val body = optText(root, "body")
        if (body.isEmpty()) return null
        val cachedHours = root.optInt("hours", hours)
        val want = TrendshiftPeriod.fromHours(hours).hours
        if (TrendshiftPeriod.fromHours(cachedHours).hours != want) return null
        return runCatching { parse(body, fetched, want) }.getOrNull()
    }

    private fun periodWhenLabel(first: JSONObject?, period: TrendshiftPeriod): String {
        if (first == null) return period.label.lowercase()
        val date = optText(first, "date").trim()
        if (date.isNotEmpty()) return date.take(10)
        val year = first.optInt("year", 0)
        val week = first.optInt("week", 0)
        if (year > 0 && week > 0) return "week $week · $year"
        val month = first.optInt("month", 0)
        if (year > 0 && month in 1..12) return "%04d-%02d".format(year, month)
        return period.label.lowercase()
    }

    /**
     * Pull the `initialData` JSON array out of Trendshift's escaped Next.js
     * flight payload (`\"initialData\":[…]`).
     */
    internal fun extractInitialData(html: String): JSONArray? {
        val key = "\\\"initialData\\\":"
        val start = html.indexOf(key)
        if (start < 0) return null
        var i = start + key.length
        if (i >= html.length || html[i] != '[') return null
        var depth = 0
        var j = i
        while (j < html.length) {
            when (html[j]) {
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        j++
                        break
                    }
                }
            }
            j++
        }
        if (depth != 0) return null
        val escaped = html.substring(i, j)
        val unescaped = unescapeJsonFragment(escaped)
        return runCatching { JSONArray(unescaped) }.getOrNull()
    }

    /** Unescape a JSON fragment that lived inside a JS string (`\"` → `"`, `\\` → `\`). */
    internal fun unescapeJsonFragment(escaped: String): String {
        val out = StringBuilder(escaped.length)
        var i = 0
        while (i < escaped.length) {
            val c = escaped[i]
            if (c == '\\' && i + 1 < escaped.length) {
                when (escaped[i + 1]) {
                    '"' -> {
                        out.append('"')
                        i += 2
                    }
                    '\\' -> {
                        out.append('\\')
                        i += 2
                    }
                    'n' -> {
                        out.append('\n')
                        i += 2
                    }
                    't' -> {
                        out.append('\t')
                        i += 2
                    }
                    'u' -> {
                        if (i + 5 < escaped.length) {
                            val hex = escaped.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                out.append(code.toChar())
                                i += 6
                            } else {
                                out.append(c)
                                i++
                            }
                        } else {
                            out.append(c)
                            i++
                        }
                    }
                    else -> {
                        out.append(escaped[i + 1])
                        i += 2
                    }
                }
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun optText(obj: JSONObject, key: String): String =
        if (obj.isNull(key)) "" else obj.optString(key, "")

    private fun parseGithubTime(text: String): Long {
        if (text.isBlank()) return 0L
        return runCatching { Instant.parse(text).epochSecond }.getOrDefault(0L)
    }
}
