package app.karmugil.trending.data

import android.content.Context
import android.util.Log
import app.karmugil.trending.core.TrendingCore
import java.io.File

/**
 * Keeps Rust's parsed slots on disk, so a cold start shows the last feed
 * at once and the app still has something to show offline. Files hold the
 * compact parsed rows, not the raw API pages.
 *
 * Score history lives in [SnapshotStore] (SQLite). The older
 * `metric_history.json` is imported once then removed.
 */
class FeedCache(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.cacheDir, "feeds")
    private val historyFile = File(appContext.cacheDir, "metric_history.json")
    private val snapshots = SnapshotStore.get(appContext)

    /** Load [slot] from disk into Rust unless Rust already has something newer. */
    fun restore(slot: String): Boolean {
        val file = fileFor(slot)
        if (!file.isFile) return false
        return try {
            TrendingCore.import(slot, file.readText())
        } catch (e: Exception) {
            Log.w(TAG, "dropping unreadable cache $slot", e)
            file.delete()
            false
        }
    }

    /**
     * Restore score-over-time samples so Rising velocity and growth charts
     * keep improving across launches and worker runs.
     */
    fun restoreHistory() {
        migrateLegacyHistoryJson()
        try {
            val json = snapshots.exportHistoryJson()
            if (json.isNotBlank() && json != "{}") {
                TrendingCore.importHistory(json)
            }
        } catch (e: Exception) {
            Log.w(TAG, "could not restore snapshot history", e)
        }
    }

    /**
     * Persist Rust's in-memory metric history into SQLite and prune old rows.
     * Call after a successful ingest (UI refresh or [WatchWorker]).
     */
    fun saveHistory() {
        try {
            val json = TrendingCore.exportHistory()
            if (json.isBlank() || json == "{}") return
            snapshots.replaceFromHistoryJson(json)
        } catch (e: Exception) {
            Log.w(TAG, "could not save snapshot history", e)
        }
    }

    /** One-shot move from the old cache JSON into SQLite. */
    private fun migrateLegacyHistoryJson() {
        if (!historyFile.isFile) return
        try {
            val text = historyFile.readText()
            if (text.isNotBlank() && text != "{}") {
                // Seed Rust first so coalesce/merge with any in-memory samples works,
                // then write the combined map to SQLite via saveHistory later — or now.
                TrendingCore.importHistory(text)
                val merged = TrendingCore.exportHistory()
                if (merged.isNotBlank() && merged != "{}") {
                    snapshots.replaceFromHistoryJson(merged)
                }
            }
            historyFile.delete()
        } catch (e: Exception) {
            Log.w(TAG, "dropping unreadable legacy metric history", e)
            historyFile.delete()
        }
    }

    /** Delete cached slots that are not in [keep], such as ones from older versions. */
    fun prune(keep: Set<String>) {
        val names = keep.map { fileFor(it).name }.toSet()
        dir.listFiles()?.filter { it.name !in names }?.forEach { it.delete() }
    }

    fun save(slot: String) {
        val json = TrendingCore.export(slot) ?: return
        saveRaw(slot, json)
    }

    /** Write an arbitrary JSON payload for a slot (used by the Kotlin-only World tab). */
    fun saveRaw(slot: String, json: String) {
        if (json.isBlank()) return
        try {
            dir.mkdirs()
            val tmp = File(dir, "${fileFor(slot).name}.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(fileFor(slot))) tmp.delete()
        } catch (e: Exception) {
            Log.w(TAG, "could not cache $slot", e)
        }
    }

    /** Read a raw cached payload without going through the Rust core. */
    fun loadRaw(slot: String): String? {
        val file = fileFor(slot)
        if (!file.isFile) return null
        return try {
            file.readText().ifBlank { null }
        } catch (e: Exception) {
            Log.w(TAG, "dropping unreadable cache $slot", e)
            file.delete()
            null
        }
    }

    private fun fileFor(slot: String) = File(dir, slot.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    private companion object {
        const val TAG = "FeedCache"
    }
}
