package app.karmugil.trending.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldFeedTest {
    @Test
    fun stripHtmlRemovesTagsAndComments() {
        val raw = "<!--Nov 21-->The joint <a href=\"./ESA\">ESA</a>–<i><b>BepiColombo</b></i> enters orbit."
        assertEquals("The joint ESA–BepiColombo enters orbit.", stripHtml(raw))
    }

    @Test
    fun parseFeaturedNewsAndMostRead() {
        val json = """
            {
              "news": [
                {
                  "story": "The <b>Moon</b> is bright.",
                  "links": [
                    {
                      "title": "Moon",
                      "displaytitle": "Moon",
                      "content_urls": { "desktop": { "page": "https://en.wikipedia.org/wiki/Moon" } }
                    }
                  ]
                }
              ],
              "mostread": {
                "articles": [
                  {
                    "title": "Main_Page",
                    "normalizedtitle": "Main Page",
                    "namespace": { "id": 0 },
                    "views": 999,
                    "content_urls": { "desktop": { "page": "https://en.wikipedia.org/wiki/Main_Page" } }
                  },
                  {
                    "title": "Kotlin_(programming_language)",
                    "displaytitle": "Kotlin (programming language)",
                    "description": "Programming language",
                    "namespace": { "id": 0 },
                    "views": 12000,
                    "view_history": [
                      { "date": "2026-11-21Z", "views": 10000 },
                      { "date": "2026-11-22Z", "views": 12000 }
                    ],
                    "content_urls": { "desktop": { "page": "https://en.wikipedia.org/wiki/Kotlin_(programming_language)" } },
                    "thumbnail": { "source": "https://example.com/k.png" }
                  },
                  {
                    "title": "Talk:Moon",
                    "namespace": { "id": 1 },
                    "views": 50,
                    "content_urls": { "desktop": { "page": "https://en.wikipedia.org/wiki/Talk:Moon" } }
                  }
                ]
              }
            }
        """.trimIndent()

        val feed = WorldFeedClient.parse(json, fetchedSec = 1_700_000_000L)
        assertEquals(1_700_000_000L, feed.fetched)
        assertEquals(1, feed.news.size)
        assertEquals("The Moon is bright.", feed.news[0].headline)
        assertEquals("https://en.wikipedia.org/wiki/Moon", feed.news[0].url)
        assertEquals(1, feed.mostRead.size)
        val article = feed.mostRead[0]
        assertEquals("Kotlin (programming language)", article.title)
        assertEquals("Programming language", article.description)
        assertEquals(12000L, article.views)
        assertTrue(article.rising)
        assertEquals(listOf(10000L, 12000L), article.viewHistory)
        assertEquals("https://example.com/k.png", article.thumbnail)
    }

    @Test
    fun cacheRoundTrip() {
        val body = """{"news":[],"mostread":{"articles":[]}}"""
        val wrapped = WorldFeedClient.wrapForCache(body, 42L)
        val feed = WorldFeedClient.parseCached(wrapped)!!
        assertEquals(42L, feed.fetched)
        assertTrue(feed.isEmpty)
    }

    @Test
    fun viewsGrowthSeriesRisingDelta() {
        val series = viewsGrowthSeries(listOf(100, 150, 200))
        assertFalse(series.cumulative.isEmpty())
        assertTrue(series.measured)
        assertEquals(100f, series.delta, 0.01f)
    }

    @Test
    fun featuredUrlsPreferWikimediaThenFallback() {
        val urls = WorldFeedClient.featuredUrls(1_700_000_000L)
        assertEquals(2, urls.size)
        assertTrue(urls[0].startsWith("https://api.wikimedia.org/feed/v1/wikipedia/en/featured/"))
        assertTrue(urls[1].startsWith("https://en.wikipedia.org/api/rest_v1/feed/featured/"))
    }
}
