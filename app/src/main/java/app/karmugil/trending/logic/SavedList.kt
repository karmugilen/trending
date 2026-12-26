package app.karmugil.trending.logic

import app.karmugil.trending.data.Saved

enum class SavedSort(val label: String) {
    NEWEST("Newest saved"),
    OLDEST("Oldest saved"),
    POINTS("Most points"),
}

enum class SavedFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    HN("HN"),
    GITHUB("GitHub"),
}

/** Pure search, filter, and sort for the Saved reading list. */
fun filterAndSortSaved(
    saved: List<Saved>,
    query: String,
    filter: SavedFilter,
    sort: SavedSort,
    seen: Set<String>,
): List<Saved> {
    val needle = query.trim().lowercase()
    val filtered = saved.filter { item ->
        val story = item.story
        val passesFilter = when (filter) {
            SavedFilter.ALL -> true
            SavedFilter.UNREAD -> !isRepoRead(story, seen)
            SavedFilter.HN -> story.id.startsWith("hn:")
            SavedFilter.GITHUB -> story.id.startsWith("gh:") || story.id.startsWith("ts:")
        }
        if (!passesFilter) return@filter false
        if (needle.isEmpty()) return@filter true
        story.title.lowercase().contains(needle) ||
            story.domain.lowercase().contains(needle) ||
            story.blurb.lowercase().contains(needle) ||
            story.meta.lowercase().contains(needle) ||
            story.tag.lowercase().contains(needle)
    }
    return when (sort) {
        SavedSort.NEWEST -> filtered.sortedByDescending { it.savedAt }
        SavedSort.OLDEST -> filtered.sortedBy { it.savedAt }
        SavedSort.POINTS -> filtered.sortedWith(
            compareByDescending<Saved> { it.story.score }.thenByDescending { it.savedAt },
        )
    }
}
