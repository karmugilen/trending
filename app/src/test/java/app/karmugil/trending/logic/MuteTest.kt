package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuteTest {
    private fun story(
        id: String = "hn:1",
        title: String = "Plain title",
        url: String = "https://example.com/post",
        blurb: String = "",
        domain: String = "",
        score: Double = 50.0,
        heat: Double = 10.0,
        flags: Int = 0,
    ) = Story(
        id = id,
        title = title,
        url = url,
        talk = "",
        score = score,
        extra = 0.0,
        meta = "",
        blurb = blurb,
        t = 1_700_000_000L,
        heat = heat,
        flags = flags,
        domain = domain,
    )

    @Test
    fun normalizeMute_trimsLowercasesAndStripsUrls() {
        assertNull(normalizeMute(""))
        assertNull(normalizeMute("   \t\n "))
        assertNull(normalizeMute("https://"))
        assertNull(normalizeMute("https://www."))
        assertNull(normalizeMute("www."))

        assertEquals("ai", normalizeMute("  AI  "))
        assertEquals("machine learning", normalizeMute("  Machine   Learning "))
        assertEquals("nytimes.com", normalizeMute("https://www.NYTimes.com/2026/04/story?ref=hn#top"))
        assertEquals("blog.rust-lang.org", normalizeMute("http://blog.rust-lang.org/2026/post"))
        assertEquals("example.com", normalizeMute("www.example.com/foo/bar"))
        assertEquals("example.com", normalizeMute("example.com/path"))
        assertEquals("example.com", normalizeMute("https://example.com:8080/path"))
        assertEquals("node.js", normalizeMute("Node.js"))
        assertEquals("facebook/react", normalizeMute("Facebook/React"))
    }

    @Test
    fun addAndRemoveMute_dedupesAndCapsAt100() {
        var list = emptyList<String>()
        for (i in 1..105) {
            list = addMute(list, "word$i")
        }
        assertEquals(MAX_MUTED, list.size)
        assertEquals("word105", list.first())
        assertFalse("word1" in list)

        val beforeDup = list
        assertEquals(beforeDup, addMute(list, "WORD105"))
        assertEquals(beforeDup, addMute(list, "   "))

        val withDomain = addMute(list, "https://www.Example.com/post")
        assertEquals("example.com", withDomain.first())
        assertFalse("example.com" in removeMute(withDomain, "https://www.EXAMPLE.com/other"))
        assertFalse("word105" in removeMute(list, "WORD105"))
    }

    @Test
    fun isMuted_domainMatchesExactAndSubdomainNotSuffix() {
        val exact = story(domain = "nytimes.com", url = "https://nytimes.com/a")
        val sub = story(domain = "cooking.nytimes.com", url = "https://cooking.nytimes.com/a")
        val www = story(domain = "", url = "https://www.nytimes.com/a")
        val fake = story(domain = "fakenytimes.com", url = "https://fakenytimes.com/a")
        val evil = story(domain = "nytimes.com.evil.org", url = "https://nytimes.com.evil.org/a")

        val muted = listOf("nytimes.com")
        assertTrue(isMuted(exact, muted))
        assertTrue(isMuted(sub, muted))
        assertTrue(isMuted(www, muted))
        assertFalse(isMuted(fake, muted))
        assertFalse(isMuted(evil, muted))
    }

    @Test
    fun isMuted_dotEntryAlsoMatchesPlainWordInTitle() {
        val nodeTitle = story(title = "Node.js 24 ships faster startup", domain = "example.com")
        val nodeJson = story(title = "Working with node.json files", domain = "example.com")
        val myNode = story(title = "Introducing mynode.js", domain = "example.com")

        val muted = listOf("node.js")
        assertTrue(isMuted(nodeTitle, muted))
        assertFalse(isMuted(nodeJson, muted))
        assertFalse(isMuted(myNode, muted))
    }

    @Test
    fun isMuted_wholeWordsAndPhrasesInTitleBlurbAndRepoName() {
        assertFalse(isMuted(story(title = "How to maintain large codebases"), listOf("ai")))
        assertTrue(isMuted(story(title = "Open-source AI agents"), listOf("ai")))
        assertTrue(isMuted(story(title = "AI-powered search"), listOf("ai")))
        assertTrue(isMuted(story(title = "Rust tool", blurb = "Built for crypto wallets"), listOf("crypto")))
        assertFalse(isMuted(story(title = "Rust tool", blurb = "Cryptography basics"), listOf("crypto")))

        assertTrue(isMuted(story(title = "Deep  Machine Learning guide"), listOf("machine learning")))
        assertFalse(isMuted(story(title = "Machine tools for learning"), listOf("machine learning")))

        // Repo name via GitHub URL even when HN title doesn't repeat it.
        val ghLinked = story(title = "Fast browser engine", url = "https://github.com/acme/turbo-web")
        assertTrue(isMuted(ghLinked, listOf("acme")))
        assertTrue(isMuted(ghLinked, listOf("turbo-web")))
        assertTrue(isMuted(ghLinked, listOf("acme/turbo-web")))
        assertFalse(isMuted(ghLinked, listOf("ac")))
    }

    @Test
    fun isMuted_alertMatchesTitleBlurbAndUrlDomain() {
        val alert = Alert(
            id = "hn:1",
            kind = AlertKind.BREAKING,
            source = Source.HN,
            title = "AI startup raises round",
            url = "https://tech.example.com/news",
            talk = "",
            score = 100.0,
            extra = 20.0,
            heat = 50.0,
            t = 1_700_000_000L,
            reason = "50/h",
            blurb = "Crypto pivot",
            meta = "",
        )
        assertTrue(isMuted(alert, listOf("ai")))
        assertTrue(isMuted(alert, listOf("crypto")))
        assertTrue(isMuted(alert, listOf("example.com")))
        assertFalse(isMuted(alert, listOf("rust")))
    }

    @Test
    fun filterFeed_adjustsMatchingAndPagingAccurately() {
        val stories = (1..50).map { i ->
            val title = if (i % 5 == 0) "AI hype #$i" else "Rust release #$i"
            story(id = "hn:$i", title = title, flags = if (i % 5 == 0) Flags.RISING else 0)
        }
        val feed = Feed(
            hotBars = emptyList(),
            newBars = emptyList(),
            shown = stories,
            peak = 50.0,
            peakHeat = 10.0,
            total = 50L,
            fetched = 1_700_000_000L,
            stale = false,
            hidden = 0,
            matching = 50,
            derived = false,
            counts = Counts(rising = 10, unread = 50),
        )

        // 10 of 50 are muted -> 40 remain; page 1 (limit 30) shows 30 with 10 left.
        val page1 = filterFeed(feed, listOf("ai"), limit = 30)
        assertEquals(30, page1.shown.size)
        assertEquals(40, page1.matching)
        assertEquals(0, page1.counts.rising)
        assertEquals(40, page1.counts.unread)
        assertTrue(page1.shown.none { "AI" in it.title })

        // Page 2 (limit 60) shows all 40 with 0 left.
        val page2 = filterFeed(feed, listOf("ai"), limit = 60)
        assertEquals(40, page2.shown.size)
        assertEquals(40, page2.matching)
    }

    @Test
    fun filterFeed_beyondCoreCapNeverLeavesDeadShowMore() {
        val fetched = (1..10).map { i ->
            story(id = "hn:$i", title = if (i <= 3) "AI #$i" else "Systems #$i")
        }
        val feed = Feed(
            hotBars = emptyList(),
            newBars = emptyList(),
            shown = fetched,
            peak = 50.0,
            peakHeat = 10.0,
            total = 500L,
            fetched = 1_700_000_000L,
            stale = false,
            hidden = 0,
            matching = 25, // core had more rows than fetched
            derived = false,
        )

        // First page of 5 still has unmuted items left from the fetched pool.
        val first = filterFeed(feed, listOf("ai"), limit = 5)
        assertEquals(5, first.shown.size)
        assertEquals(22, first.matching) // 25 - 3 muted seen

        // Once limit reaches all unmuted items from the capped pool, matching equals shown.size.
        val exhausted = filterFeed(feed, listOf("ai"), limit = 10)
        assertEquals(7, exhausted.shown.size)
        assertEquals(7, exhausted.matching)
    }

    @Test
    fun filterFeed_withoutMutesStillShowsOnePageAtATime() {
        val fetched = (1..10).map { i ->
            story(id = "hn:$i", title = if (i <= 3) "AI #$i" else "Systems #$i")
        }
        val feed = Feed(
            hotBars = emptyList(),
            newBars = emptyList(),
            shown = fetched,
            peak = 50.0,
            peakHeat = 10.0,
            total = 500L,
            fetched = 1_700_000_000L,
            stale = false,
            hidden = 0,
            matching = 25, // core had more rows than fetched
            derived = false,
        )

        // First page of 5 still has unmuted items left from the fetched pool.
        val first = filterFeed(feed, emptyList(), limit = 2)
        assertEquals(2, first.shown.size)
        assertEquals(feed.matching, first.matching)
        val exhausted = filterFeed(feed, emptyList(), limit = feed.shown.size + 1)
        assertEquals(feed.shown.size, exhausted.shown.size)
        assertEquals(exhausted.shown.size, exhausted.matching)
    }

    @Test
    fun filterBriefing_removesMutedFromAllSections() {
        val keep = story(id = "hn:1", title = "SQLite 4")
        val drop = story(id = "hn:2", title = "AI wrapper", domain = "spam.io")
        val briefing = Briefing(
            periodStart = 100L,
            periodEnd = 200L,
            readTimeMins = 2,
            brokeOut = listOf(keep, drop),
            affectsYou = listOf(drop),
            crossSource = listOf(keep),
            forYou = listOf(drop, keep),
            caughtUpCount = 0,
        )

        val filtered = filterBriefing(briefing, listOf("ai"))
        assertEquals(listOf(keep), filtered.brokeOut)
        assertTrue(filtered.affectsYou.isEmpty())
        assertEquals(listOf(keep), filtered.crossSource)
        assertEquals(listOf(keep), filtered.forYou)
    }

    @Test
    fun muteRules_matchesLegacyBehaviorAcrossVariedSample() {
        val sampleMutes = listOf(
            "   ",
            "https://",
            "https://www.NYTimes.com/2026/news?ref=hn",
            "SUB.Example.org:8080/path",
            "node.js",
            "  Machine   Learning ",
            "AI",
            "crypto",
            "acme/turbo-web",
            "rust-lang.org",
            "c++",
            "zero-day",
            "example.io",
            "ai", // duplicate
        )
        val stories = listOf(
            story(id = "hn:1", title = "Plain Rust post", url = "https://kernel.org/a", domain = "kernel.org"),
            story(id = "hn:2", title = "Open-source AI agents", url = "https://foo.dev/p", domain = "foo.dev"),
            story(id = "hn:3", title = "How to maintain databases", url = "https://foo.dev/p", domain = "foo.dev"),
            story(id = "hn:4", title = "Morning briefing", url = "https://cooking.nytimes.com/a", domain = "cooking.nytimes.com"),
            story(id = "hn:5", title = "Lookalike", url = "https://fakenytimes.com/a", domain = "fakenytimes.com"),
            story(id = "hn:6", title = "Node.js 24 ships faster", url = "https://dev.to/a", domain = "dev.to"),
            story(id = "hn:7", title = "Inspecting node.json files", url = "https://dev.to/a", domain = "dev.to"),
            story(id = "hn:8", title = "Deep\t\nMachine  Learning notes", url = "https://ml.dev/1", domain = "ml.dev"),
            story(id = "hn:9", title = "Machine tools for learning", url = "https://ml.dev/2", domain = "ml.dev"),
            story(id = "hn:10", title = "Wallet", blurb = "Built for CRYPTO holders", url = "https://w.dev/1", domain = "w.dev"),
            story(id = "hn:11", title = "Security", blurb = "Cryptography primer", url = "https://w.dev/2", domain = "w.dev"),
            story(id = "gh:12", title = "Fast browser", url = "https://github.com/acme/turbo-web", domain = ""),
            story(id = "gh:13", title = "Other repo", url = "https://github.com/acme/other", domain = ""),
            story(id = "hn:14", title = "Subdomain hit", url = "https://a.sub.example.org/x", domain = ""),
            story(id = "hn:15", title = "Parent domain miss", url = "https://example.org/x", domain = "example.org"),
            story(id = "hn:16", title = "Critical zero-day found", url = "https://sec.dev/1", domain = "sec.dev"),
            story(id = "hn:17", title = "Rust release", url = "https://blog.rust-lang.org/2026", domain = "blog.rust-lang.org"),
            story(id = "hn:18", title = "C++ 26 ranges", url = "https://isocpp.org/a", domain = "isocpp.org"),
            story(id = "hn:19", title = "Empty fields", url = "", domain = "", blurb = ""),
        )

        val rules = MuteRules.of(sampleMutes)
        for (s in stories) {
            val legacy = legacyIsMuted(s.title, s.blurb, s.url, s.domain, sampleMutes)
            assertEquals("Mismatch on ${s.id} (${s.title})", legacy, isMuted(s, sampleMutes))
            assertEquals("MuteRules mismatch on ${s.id}", legacy, rules.matches(s))
        }

        // Empty or blank-only mute lists produce empty rules and never match.
        assertTrue(MuteRules.of(emptyList()).isEmpty)
        assertTrue(MuteRules.of(listOf("   ", "https://", "www.")).isEmpty)
        for (s in stories) {
            assertFalse(isMuted(s, emptyList()))
            assertFalse(isMuted(s, listOf("   ", "https://")))
        }

        // Caching reuses the prepared MuteRules instance for equal lists.
        val first = MuteRules.of(listOf("ai", "example.com"))
        val second = MuteRules.of(listOf("ai", "example.com"))
        assertTrue(first === second)
    }

    /** Reference implementation of the original per-story regex matching logic. */
    private fun legacyIsMuted(
        title: String,
        blurb: String,
        url: String,
        domain: String,
        muted: List<String>,
    ): Boolean {
        if (muted.isEmpty()) return false
        fun cleanHost(host: String) = host.trim().lowercase().removePrefix("www.").trim('.')
        fun hostFromUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() || "://" !in trimmed) return ""
            var auth = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            if ('@' in auth) auth = auth.substringAfterLast('@')
            return auth.substringBefore(':')
        }
        fun ghRepo(rawUrl: String): String {
            if (cleanHost(hostFromUrl(rawUrl)) != "github.com") return ""
            val path = rawUrl.trim().substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#')
            val parts = path.split('/').filter { it.isNotEmpty() }
            return if (parts.size < 2) "" else "${parts[0]}/${parts[1]}"
        }
        fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()
        fun wordChar(c: Char) = c.isLetterOrDigit() || c == '_'
        fun hasPhrase(haystack: String, needle: String): Boolean {
            if (haystack.isEmpty() || needle.isEmpty()) return false
            var idx = haystack.indexOf(needle)
            while (idx >= 0) {
                val end = idx + needle.length
                if ((idx == 0 || !wordChar(haystack[idx - 1])) &&
                    (end == haystack.length || !wordChar(haystack[end]))
                ) {
                    return true
                }
                idx = haystack.indexOf(needle, idx + 1)
            }
            return false
        }
        fun matchDom(host: String, entry: String) = host.isNotEmpty() && (host == entry || host.endsWith(".$entry"))

        val storyDomain = cleanHost(domain)
        val urlHost = cleanHost(hostFromUrl(url))
        val titleNorm = norm(title)
        val blurbNorm = norm(blurb)
        val repoNorm = ghRepo(url).lowercase()

        for (raw in muted) {
            val entry = normalizeMute(raw) ?: continue
            if ('.' in entry && ' ' !in entry) {
                if (matchDom(storyDomain, entry) || matchDom(urlHost, entry) || hasPhrase(titleNorm, entry)) {
                    return true
                }
            } else {
                if (hasPhrase(titleNorm, entry) || hasPhrase(blurbNorm, entry) || hasPhrase(repoNorm, entry)) {
                    return true
                }
            }
        }
        return false
    }
}
