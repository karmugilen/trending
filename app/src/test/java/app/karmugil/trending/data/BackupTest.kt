package app.karmugil.trending.data

import app.karmugil.trending.logic.ChartMethod
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Flags
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.Story
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private fun story(id: String, title: String = "Title $id", score: Double = 42.0) = Story(
        id = id,
        title = title,
        url = "https://example.com/$id",
        talk = "https://news.ycombinator.com/item?id=1",
        score = score,
        extra = 12.0,
        meta = "Rust",
        blurb = "Summary",
        t = 1_700_000_000L,
        flags = Flags.RISING,
        tag = "",
        domain = "example.com",
    )

    @Test
    fun roundTrip_preservesAllSettingsListsSavedAndReadMarks() {
        val originalSettings = Settings(
            source = Source.GH,
            mode = Mode.RISING,
            hours = 12,
            seen = listOf("hn:1", "gh:2"),
            themeMode = ThemeMode.BLACK,
            palette = 3,
            dynamicColor = false,
            hideSpam = false,
            chartStyle = ChartStyle.LINE,
            chartMethod = ChartMethod.MEASURED,
            openInApp = false,
            notify = true,
            notifyBreaking = false,
            notifySecurity = true,
            interests = listOf("rust", "sqlite"),
            sensitivity = 2,
            intervalMin = 60,
            notifyHn = true,
            notifyGh = false,
            stackDependencies = listOf("tokio", "react"),
            ghOfficial = true,
            showWorld = true,
            showHn = true,
            showTrending = false,
            showTrendshift = true,
            showNew = true,
            ghSource = GitHubSourceFilter.TRENDSHIFT,
            ghSort = GitHubSort.STARS,
            ghMinForks = 25,
            compactCards = false,
            reduceMotion = true,
            swipeActions = false,
            showMovers = true,
            muted = listOf("example.com", "crypto"),
            onboarded = true,
        )
        val saved = listOf(
            Saved(story("hn:10", score = 200.0), savedAt = 1_700_000_500L),
            Saved(story("gh:20", score = 900.0), savedAt = 1_700_000_100L),
        )

        val encoded = Backup.encode(originalSettings, saved, exportedAtSec = 1_700_001_000L)
        val decoded = Backup.decode(encoded)
        assertTrue(decoded is Backup.DecodeResult.Ok)
        val payload = (decoded as Backup.DecodeResult.Ok).payload

        assertEquals(Backup.VERSION, payload.version)
        assertEquals(1_700_001_000L, payload.exportedAtSec)
        assertEquals(ThemeMode.BLACK, payload.settings.themeMode)
        assertEquals(3, payload.settings.palette)
        assertFalse(payload.settings.dynamicColor)
        assertEquals(ChartStyle.LINE, payload.settings.chartStyle)
        assertEquals(ChartMethod.MEASURED, payload.settings.chartMethod)
        assertEquals(GitHubSourceFilter.TRENDSHIFT, payload.settings.ghSource)
        assertEquals(GitHubSort.STARS, payload.settings.ghSort)
        assertEquals(25, payload.settings.ghMinForks)
        assertFalse(payload.settings.compactCards)
        assertTrue(payload.settings.reduceMotion)
        assertFalse(payload.settings.swipeActions)
        assertTrue(payload.settings.showMovers)
        assertEquals(listOf("rust", "sqlite"), payload.interests)
        assertEquals(listOf("example.com", "crypto"), payload.mutes)
        assertEquals(listOf("tokio", "react"), payload.stack)
        assertEquals(listOf("hn:1", "gh:2"), payload.readMarks)
        assertEquals(2, payload.saved.size)
        assertEquals("hn:10", payload.saved[0].story.id)
        assertEquals(1_700_000_500L, payload.saved[0].savedAt)
        assertTrue(payload.summary().describe().contains("2 saved stories"))
    }

    @Test
    fun decode_ignoresUnknownFields() {
        val json = """
            {
              "format": "trending-backup",
              "version": 1,
              "futureFlag": true,
              "settings": {
                "themeMode": "light",
                "unknownSetting": 999,
                "nestedExtra": {"a": 1}
              },
              "interests": ["zig"],
              "mutes": ["https://www.Spam.io/article"],
              "stack": ["sqlite"],
              "saved": [
                {
                  "id": "hn:99",
                  "title": "Test",
                  "savedAt": 1234,
                  "futureField": "ignored"
                }
              ],
              "readMarks": ["hn:99"]
            }
        """.trimIndent()

        val result = Backup.decode(json)
        assertTrue(result is Backup.DecodeResult.Ok)
        val payload = (result as Backup.DecodeResult.Ok).payload
        assertEquals(ThemeMode.LIGHT, payload.settings.themeMode)
        assertEquals(listOf("spam.io"), payload.mutes)
        assertEquals(1, payload.saved.size)
        assertEquals("hn:99", payload.saved[0].story.id)
    }

    @Test
    fun merge_mergesSavedAndReadMarksByIdReplacesSettingsAndNeverClearsOnboarded() {
        val currentSettings = Settings(
            themeMode = ThemeMode.DARK,
            compactCards = true,
            seen = listOf("hn:1", "hn:2"),
            onboarded = true,
            lastBriefingSeenSec = 500L,
        )
        val currentSaved = listOf(
            Saved(story("hn:1", title = "Local old"), savedAt = 100L),
            Saved(story("hn:2", title = "Local only"), savedAt = 300L),
        )

        val backupJson = JSONObject(Backup.encode(
            Settings(
                themeMode = ThemeMode.LIGHT,
                compactCards = false,
                reduceMotion = true,
                interests = listOf("rust"),
                muted = listOf("hype.io"),
                stackDependencies = listOf("postgres"),
                seen = listOf("hn:2", "hn:3"),
                onboarded = false,
            ),
            listOf(
                Saved(story("hn:1", title = "Backup newer"), savedAt = 250L),
                Saved(story("gh:3", title = "Backup only"), savedAt = 400L),
            ),
        ))
        // Explicitly force onboarded=false in JSON.
        backupJson.getJSONObject("settings").put("onboarded", false)

        val decoded = Backup.decode(backupJson.toString()) as Backup.DecodeResult.Ok
        val merged = Backup.merge(currentSettings, currentSaved, decoded.payload)

        // Settings replaced, onboarded never restored as false.
        assertEquals(ThemeMode.LIGHT, merged.settings.themeMode)
        assertFalse(merged.settings.compactCards)
        assertTrue(merged.settings.reduceMotion)
        assertTrue(merged.settings.onboarded)
        assertEquals(listOf("rust"), merged.settings.interests)
        assertEquals(listOf("hype.io"), merged.settings.muted)
        assertEquals(listOf("postgres"), merged.settings.stackDependencies)
        assertEquals(500L, merged.settings.lastBriefingSeenSec)

        // Read marks merged by id without duplicates.
        assertEquals(listOf("hn:1", "hn:2", "hn:3"), merged.settings.seen)

        // Saved merged by id, newer savedAt wins, sorted newest first.
        assertEquals(listOf("gh:3", "hn:2", "hn:1"), merged.saved.map { it.story.id })
        assertEquals("Backup newer", merged.saved.first { it.story.id == "hn:1" }.story.title)
    }

    @Test
    fun decode_restoresOlderSchemaBackupMissingShowMovers() {
        val olderBackup = """
            {
              "format": "trending-backup",
              "version": 1,
              "settings": {
                "themeMode": "dark",
                "chartStyle": "dots"
              },
              "interests": ["rust"],
              "mutes": [],
              "stack": [],
              "saved": [],
              "readMarks": ["hn:1"]
            }
        """.trimIndent()
        val result = Backup.decode(olderBackup)
        assertTrue(result is Backup.DecodeResult.Ok)
        val payload = (result as Backup.DecodeResult.Ok).payload
        // Missing showMovers defaults cleanly to the new open-by-default setting.
        assertTrue(payload.settings.showMovers)
    }

    @Test
    fun decode_migratesRealisticSnapshotsFrom0ac68e7AndCbfe719PreservingAllUserData() {
        // Realistic saved states from commit 0ac68e7 (showMovers=false, all 5 legacy feeds on)
        // and commit cbfe719 (showMovers=true, all 5 legacy feeds on), with each feed as last selected.
        data class LegacySelection(
            val label: String,
            val source: String,
            val ghOfficial: Boolean,
            val spikes: Boolean,
            val trendshift: Boolean,
            val world: Boolean,
            val mode: String,
            val expectedFeed: FeedId,
            val expectedMode: Mode,
        )

        val selections = listOf(
            LegacySelection("HN", "hn", false, false, false, false, "hot", FeedId.HN, Mode.HOT),
            LegacySelection("Trending", "gh", true, false, false, false, "hot", FeedId.GITHUB, Mode.HOT),
            LegacySelection("Shift", "hn", false, false, true, false, "hot", FeedId.GITHUB, Mode.HOT),
            LegacySelection("New", "gh", false, false, false, false, "new", FeedId.GITHUB, Mode.NEW),
            LegacySelection("Spikes", "hn", false, true, false, false, "rising", FeedId.HN, Mode.SPIKES),
            LegacySelection("World", "hn", false, false, false, true, "hot", FeedId.WORLD, Mode.HOT),
        )

        for (showMoversFromCommit in listOf(false /* 0ac68e7 */, true /* cbfe719 */)) {
            for (sel in selections) {
                val legacyJson = """
                    {
                      "format": "trending-backup",
                      "version": 1,
                      "exportedAt": 1700000000,
                      "settings": {
                        "source": "${sel.source}",
                        "mode": "${sel.mode}",
                        "hours": 6,
                        "themeMode": "black",
                        "palette": 2,
                        "dynamicColor": false,
                        "hideSpam": true,
                        "chartStyle": "dots",
                        "chartMethod": "estimate",
                        "openInApp": true,
                        "notify": true,
                        "notifyBreaking": true,
                        "notifySecurity": true,
                        "sensitivity": 2,
                        "intervalMin": 30,
                        "notifyHn": true,
                        "notifyGh": true,
                        "ghOfficial": ${sel.ghOfficial},
                        "spikes": ${sel.spikes},
                        "world": ${sel.world},
                        "trendshift": ${sel.trendshift},
                        "showWorld": true,
                        "showHn": true,
                        "showTrending": true,
                        "showTrendshift": true,
                        "showNew": true,
                        "showSpikes": true,
                        "compactCards": true,
                        "reduceMotion": false,
                        "swipeActions": true,
                        "showMovers": $showMoversFromCommit
                      },
                      "interests": ["rust", "sqlite", "linux"],
                      "mutes": ["spam.example", "crypto"],
                      "stack": ["tokio", "openssl"],
                      "saved": [
                        {
                          "id": "hn:1001",
                          "title": "SQLite WAL internals",
                          "url": "https://sqlite.org/wal.html",
                          "talk": "https://news.ycombinator.com/item?id=1001",
                          "score": 420.0,
                          "extra": 95.0,
                          "meta": "alice",
                          "blurb": "",
                          "t": 1699999000,
                          "domain": "sqlite.org",
                          "savedAt": 1699999500
                        },
                        {
                          "id": "ts:1:77",
                          "title": "acme/fast-db",
                          "url": "https://github.com/acme/fast-db",
                          "score": 5200.0,
                          "extra": 800.0,
                          "meta": "Rust",
                          "blurb": "Fast embedded DB",
                          "t": 1699998000,
                          "savedAt": 1699999200
                        }
                      ],
                      "readMarks": ["hn:1001", "gh:trending:acme_fast-db", "repo:acme/fast-db"]
                    }
                """.trimIndent()

                val decoded = Backup.decode(legacyJson)
                assertTrue("Failed decoding ${sel.label}", decoded is Backup.DecodeResult.Ok)
                val payload = (decoded as Backup.DecodeResult.Ok).payload
                val merged = Backup.merge(
                    currentSettings = Settings(onboarded = true),
                    currentSaved = emptyList(),
                    payload = payload,
                )

                // Feed & mode migrated cleanly.
                assertEquals("Feed for ${sel.label}", sel.expectedFeed, merged.settings.feedId())
                assertEquals("Mode for ${sel.label}", sel.expectedMode, merged.settings.mode)
                assertEquals(GitHubSourceFilter.ALL, merged.settings.ghSource)

                // All 5 user data categories completely preserved.
                assertEquals(listOf("hn:1001", "ts:1:77"), merged.saved.map { it.story.id })
                assertEquals(listOf("hn:1001", "gh:trending:acme_fast-db", "repo:acme/fast-db"), merged.settings.seen)
                assertEquals(listOf("spam.example", "crypto"), merged.settings.muted)
                assertEquals(listOf("rust", "sqlite", "linux"), merged.settings.interests)
                assertEquals(listOf("tokio", "openssl"), merged.settings.stackDependencies)

                // Alert settings completely preserved.
                assertTrue(merged.settings.notify)
                assertTrue(merged.settings.notifyBreaking)
                assertTrue(merged.settings.notifySecurity)
                assertTrue(merged.settings.notifyHn)
                assertTrue(merged.settings.notifyGh)
                assertEquals(2, merged.settings.sensitivity)
                assertEquals(30, merged.settings.intervalMin)

                // Existing feeds stayed on (no surprise disables).
                assertTrue(merged.settings.showHn)
                assertTrue(merged.settings.showTrending)
                assertTrue(merged.settings.showTrendshift)
                assertTrue(merged.settings.showNew)
                assertTrue(merged.settings.showWorld)
                assertTrue(merged.settings.onboarded)
            }
        }
    }

    @Test
    fun decode_rejectsDamagedAndWrongTypeInputsWithClearMessages() {
        val cases = listOf(
            "" to "empty",
            "   " to "empty",
            "{not json" to "JSON",
            "[1,2,3]" to "JSON",
            """{"format":"other-app","version":1}""" to "not a Trending backup",
            """{"format":"trending-backup"}""" to "version",
            """{"format":"trending-backup","version":"1"}""" to "whole number",
            """{"format":"trending-backup","version":99}""" to "newer",
            """{"format":"trending-backup","version":0}""" to "Unsupported",
            """{"format":"trending-backup","version":1,"settings":"oops"}""" to "settings",
            """{"format":"trending-backup","version":1,"settings":{"notify":"yes"}}""" to "notify",
            """{"format":"trending-backup","version":1,"settings":{"palette":"blue"}}""" to "palette",
            """{"format":"trending-backup","version":1,"settings":{"themeMode":123}}""" to "themeMode",
            """{"format":"trending-backup","version":1,"interests":"rust"}""" to "interests",
            """{"format":"trending-backup","version":1,"interests":[123]}""" to "interests",
            """{"format":"trending-backup","version":1,"mutes":[true]}""" to "mutes",
            """{"format":"trending-backup","version":1,"readMarks":{}}""" to "readMarks",
            """{"format":"trending-backup","version":1,"saved":["bad"]}""" to "Saved story",
            """{"format":"trending-backup","version":1,"saved":[{"title":"no id"}]}""" to "missing an id",
            """{"format":"trending-backup","version":1,"saved":[{"id":"hn:1","score":"high"}]}""" to "score",
        )
        for ((input, expectedFragment) in cases) {
            val res = Backup.decode(input)
            assertTrue("Expected error for: $input", res is Backup.DecodeResult.Error)
            val msg = (res as Backup.DecodeResult.Error).message
            assertTrue(
                "Expected '$expectedFragment' in '$msg' for input: $input",
                msg.contains(expectedFragment, ignoreCase = true),
            )
        }
    }

    @Test
    fun decode_rejectsInputsOverTenMegabytes() {
        val oversized = ByteArray(Backup.MAX_BYTES + 1) { ' '.code.toByte() }
        val res = Backup.decode(oversized)
        assertTrue(res is Backup.DecodeResult.Error)
        assertTrue((res as Backup.DecodeResult.Error).message.contains("10 MB"))
    }
}
