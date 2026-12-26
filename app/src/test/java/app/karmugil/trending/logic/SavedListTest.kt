package app.karmugil.trending.logic

import app.karmugil.trending.data.Saved
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedListTest {
    private fun saved(
        id: String,
        title: String,
        score: Double,
        savedAt: Long,
        domain: String = "",
        meta: String = "",
    ) = Saved(
        story = Story(
            id = id,
            title = title,
            url = "https://example.com/$id",
            talk = "",
            score = score,
            extra = 0.0,
            meta = meta,
            blurb = "",
            t = savedAt - 100,
            domain = domain,
        ),
        savedAt = savedAt,
    )

    private val items = listOf(
        saved("hn:1", "SQLite 4", score = 350.0, savedAt = 100L, domain = "sqlite.org"),
        saved("gh:2", "zig-http", score = 900.0, savedAt = 300L, meta = "Zig"),
        saved("hn:3", "Rust async notes", score = 120.0, savedAt = 200L, domain = "rust-lang.org"),
        saved("world:4", "World event", score = 5000.0, savedAt = 250L, domain = "wikipedia.org"),
    )

    @Test
    fun sortOrders_newestOldestAndMostPoints() {
        assertEquals(
            listOf("gh:2", "world:4", "hn:3", "hn:1"),
            filterAndSortSaved(items, "", SavedFilter.ALL, SavedSort.NEWEST, emptySet()).map { it.story.id },
        )
        assertEquals(
            listOf("hn:1", "hn:3", "world:4", "gh:2"),
            filterAndSortSaved(items, "", SavedFilter.ALL, SavedSort.OLDEST, emptySet()).map { it.story.id },
        )
        assertEquals(
            listOf("world:4", "gh:2", "hn:1", "hn:3"),
            filterAndSortSaved(items, "", SavedFilter.ALL, SavedSort.POINTS, emptySet()).map { it.story.id },
        )
    }

    @Test
    fun filtersAndSearchCombineCleanly() {
        val seen = setOf("hn:1", "world:4")
        assertEquals(
            listOf("gh:2", "hn:3"),
            filterAndSortSaved(items, "", SavedFilter.UNREAD, SavedSort.NEWEST, seen).map { it.story.id },
        )
        assertEquals(
            listOf("hn:3", "hn:1"),
            filterAndSortSaved(items, "", SavedFilter.HN, SavedSort.NEWEST, seen).map { it.story.id },
        )
        assertEquals(
            listOf("gh:2"),
            filterAndSortSaved(items, "", SavedFilter.GITHUB, SavedSort.NEWEST, seen).map { it.story.id },
        )
        // Cross-source Trendshift repo counts as GitHub and matches canonical repo: read marks.
        val tsSaved = Saved(
            story = Story(
                id = "ts:1:99",
                title = "Acme/Fast",
                url = "https://github.com/Acme/Fast",
                talk = "",
                score = 1200.0,
                extra = 300.0,
                meta = "Rust",
                blurb = "",
                t = 100L,
            ),
            savedAt = 400L,
        )
        val withTs = items + tsSaved
        assertEquals(
            listOf("ts:1:99", "gh:2"),
            filterAndSortSaved(withTs, "", SavedFilter.GITHUB, SavedSort.NEWEST, emptySet()).map { it.story.id },
        )
        assertEquals(
            listOf("gh:2", "hn:3"),
            filterAndSortSaved(
                withTs,
                "",
                SavedFilter.UNREAD,
                SavedSort.NEWEST,
                seen + canonicalSeenToken("acme/fast"),
            ).map { it.story.id },
        )
        assertEquals(
            listOf("gh:2"),
            filterAndSortSaved(items, "zig", SavedFilter.ALL, SavedSort.NEWEST, seen).map { it.story.id },
        )
        assertEquals(
            listOf("hn:1"),
            filterAndSortSaved(items, "sqlite.org", SavedFilter.HN, SavedSort.NEWEST, emptySet()).map { it.story.id },
        )
    }
}
