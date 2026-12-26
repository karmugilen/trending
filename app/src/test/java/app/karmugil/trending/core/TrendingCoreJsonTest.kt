package app.karmugil.trending.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendingCoreJsonTest {
    @Test
    fun decodeFeed_nullNotice_becomesNullNotLiteralNull() {
        val raw = """
            {
                "ok": true,
                "total": 1,
                "peak": 42.0,
                "peakHeat": 10.0,
                "hotBars": [1.0],
                "newBars": [1.0],
                "shown": [
                    {
                        "id": "hn:1",
                        "title": "Hello",
                        "url": "https://example.com",
                        "talk": null,
                        "score": 42.0,
                        "extra": 5.0,
                        "meta": null,
                        "blurb": null,
                        "t": 1700000000,
                        "heat": 10.0,
                        "flags": 0,
                        "tag": null,
                        "matched": null,
                        "domain": null,
                        "sparkline": null,
                        "spark": [],
                        "affects_stack": null,
                        "cross_source": false
                    }
                ],
                "hidden": 0,
                "matching": 1,
                "topics": [{"word": null, "count": 1, "lift": 0.0, "fresh": false}],
                "langs": [{"name": null, "count": 1}],
                "counts": {"security": 0, "interest": 0, "rising": 0, "unread": 1},
                "fetched": 1700000100,
                "stale": false,
                "derived": false,
                "notice": null
            }
        """.trimIndent()

        val feed = TrendingCoreJson.decodeFeed(JSONObject(raw))

        assertNull(feed.notice)
        val story = feed.shown.single()
        assertEquals("", story.talk)
        assertEquals("", story.meta)
        assertEquals("", story.blurb)
        assertEquals("", story.tag)
        assertEquals("", story.matched)
        assertEquals("", story.domain)
        assertEquals("", story.sparkline)
        assertEquals("", story.affectsStack)
        assertEquals("", feed.topics.single().word)
        assertEquals("", feed.langs.single().name)
    }

    @Test
    fun decodeFeed_blankOrMissingNotice_becomesNull_realNoticePreserved() {
        val blank = TrendingCoreJson.decodeFeed(JSONObject("""{"notice": "   "}"""))
        val missing = TrendingCoreJson.decodeFeed(JSONObject("""{}"""))
        val real = TrendingCoreJson.decodeFeed(JSONObject("""{"notice": "Re-ranked by engagement"}"""))

        assertNull(blank.notice)
        assertNull(missing.notice)
        assertEquals("Re-ranked by engagement", real.notice)
    }

    @Test
    fun decodeAlerts_nullFieldsBecomeEmptyAndFallbackStateKept() {
        val raw = """
            {
                "alerts": [
                    {
                        "id": "hn:9",
                        "kind": "breaking",
                        "source": "hn",
                        "title": "Fast mover",
                        "url": "https://example.com",
                        "talk": null,
                        "reason": null,
                        "blurb": null,
                        "meta": null
                    }
                ],
                "state": null,
                "suppressed": 0
            }
        """.trimIndent()

        val res = TrendingCoreJson.decodeAlerts(JSONObject(raw), fallbackState = "{}")

        assertEquals("{}", res.state)
        val alert = res.alerts.single()
        assertEquals("", alert.talk)
        assertEquals("", alert.reason)
        assertEquals("", alert.blurb)
        assertEquals("", alert.meta)
    }
}
