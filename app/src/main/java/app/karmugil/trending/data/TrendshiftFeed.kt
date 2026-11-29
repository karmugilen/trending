package app.karmugil.trending.data

import app.karmugil.trending.logic.Counts
import app.karmugil.trending.logic.Feed
import app.karmugil.trending.logic.Story
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant

/**
 * Monthly repository engagements from [trendshift.io](https://trendshift.io/monthly).
 *
 * Trendshift is a Next.js app; the ranked list is embedded in the HTML flight
 * payload as `initialData`. We parse that on device — no Trendshift API key.
 */
object TrendshiftFeedClient {
    const val PAGE_URL = "https://trendshift.io/monthly"
    /** Legacy path still redirects here; kept as a fetch fallback. */
    const val ENGAGEMENTS_URL = "https://trendshift.io/repository-engagements"

    private const val CACHE_SLOT = "ui:trendshift"

    fun cacheSlot(): String = CACHE_SLOT

    suspend fun fetchRaw(client: FeedClient): String {
        var last: Exception? = null
        for (url in listOf(PAGE_URL, ENGAGEMENTS_URL)) {
            try {
                return client.fetch(url)
            } catch (e: Exception) {
                last = e
            }
        }
        throw (last ?: IOException("Trendshift unavailable"))
    }

    /**
     * Parse the monthly engagements list out of Trendshift HTML (or a fragment
     * that still contains the escaped `initialData` array).
     */
    fun parse(html: String, fetchedSec: Long): Feed {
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
            val fullName = obj.optString("full_name").trim()
            if (fullName.isEmpty() || !fullName.contains('/')) continue
            val stars = obj.optDouble("repository_stars", 0.0)
            val gained = obj.optDouble("repository_stars_gained", 0.0)
            val forksGained = obj.optDouble("repository_forks_gained", 0.0)
            // Trendshift-style: star gains dominate; forks add a light second signal.
            val heat = when {
                gained > 0.0 -> gained + forksGained * 0.35
                else -> obj.optDouble("score", stars)
            }
            val repoId = obj.optLong("repository_id", 0L)
            val id = if (repoId > 0L) "ts:$repoId" else "ts:${fullName.replace('/', '_')}"
            val url = "https://github.com/$fullName"
            val created = parseGithubTime(obj.optString("repository_created_at"))
            val lang = obj.optString("repository_language")
                .ifBlank { obj.optString("language") }
            val tags = obj.optJSONArray("tags")
            val tagLabel = buildString {
                if (tags != null) {
                    for (t in 0 until tags.length().coerceAtMost(3)) {
                        val name = tags.optJSONObject(t)?.optString("display_name").orEmpty()
                        if (name.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append(name)
                        }
                    }
                }
            }
            val blurb = obj.optString("repository_description").trim()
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
                t = if (created > 0L) created else fetchedSec,
                heat = heat,
                domain = "trendshift.io",
            )
            stories.add(story)
            peak = maxOf(peak, stars)
            peakHeat = maxOf(peakHeat, heat)
        }
        if (stories.isEmpty()) {
            throw IOException("Trendshift engagement list had no repos")
        }
        val year = items.optJSONObject(0)?.optInt("year", 0) ?: 0
        val month = items.optJSONObject(0)?.optInt("month", 0) ?: 0
        val whenLabel = if (year > 0 && month in 1..12) {
            "%04d-%02d".format(year, month)
        } else {
            "this month"
        }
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
            notice = "Monthly engagements from trendshift.io · $whenLabel",
        )
    }

    fun wrapForCache(html: String, fetchedSec: Long): String =
        JSONObject()
            .put("fetched", fetchedSec)
            .put("body", html)
            .toString()

    fun parseCached(raw: String): Feed? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val fetched = root.optLong("fetched", 0L)
        if (fetched <= 0L) return null
        val body = root.optString("body")
        if (body.isEmpty()) return null
        return runCatching { parse(body, fetched) }.getOrNull()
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

    private fun parseGithubTime(text: String): Long {
        if (text.isBlank()) return 0L
        return runCatching { Instant.parse(text).epochSecond }.getOrDefault(0L)
    }
}
