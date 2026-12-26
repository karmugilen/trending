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
 *
 * History restore and save share one lock. Saves are refused until this
 * process has restored successfully, so an early onStop or refresh cannot
 * export a nearly empty Rust map and wipe two weeks of SQLite samples.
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
     *
     * Merges disk history with any samples already ingested into Rust in this
     * process, then imports once. Concurrent [saveHistory] waits on the same lock.
     * Sets the restored flag only when live export and (if needed) import succeed;
     * an empty table on first run counts as success.
     */
    fun restoreHistory() {
        if (historyRestored) return
        synchronized(historyLock) {
            if (historyRestored) return
            migrateLegacyHistoryJson()
            try {
                // Must throw on DB failure — never treat an error as an empty map.
                val disk = snapshots.exportHistoryJson()
                val live = try {
                    TrendingCore.exportHistory()
                } catch (e: Exception) {
                    Log.w(TAG, "could not export live history during restore", e)
                    // Failed restore: do not import disk alone (would replace newer samples).
                    return
                }
                val merged = HistoryMerge.mergeJson(disk, live)
                if (merged.isNotBlank() && merged != "{}") {
                    val ok = try {
                        TrendingCore.importHistory(merged)
                    } catch (e: Exception) {
                        Log.w(TAG, "importHistory threw during restore", e)
                        false
                    }
                    if (!HistoryMerge.restoreSucceeded(liveExportFailed = false, importFailed = !ok)) {
                        Log.w(TAG, "importHistory returned false; leaving history unrestored")
                        return
                    }
                }
                historyRestored = true
            } catch (e: Exception) {
                Log.w(TAG, "could not restore snapshot history", e)
                // Leave historyRestored false so saveHistory cannot wipe SQLite.
            }
        }
    }

    /**
     * Persist Rust's in-memory metric history into SQLite and prune old rows.
     * No-ops until [restoreHistory] has succeeded in this process.
     * Throttled so a multi-source refresh does not re-export the full map
     * across JNI for every slot; pass [force] on process stop.
     */
    fun saveHistory(force: Boolean = false) {
        synchronized(historyLock) {
            if (!HistoryMerge.canSave(historyRestored)) return
            val now = System.currentTimeMillis()
            if (!force && now - lastHistorySaveMs < HISTORY_SAVE_MIN_MS) return
            try {
                val json = TrendingCore.exportHistory()
                if (json.isBlank() || json == "{}") return
                snapshots.replaceFromHistoryJson(json)
                lastHistorySaveMs = now
            } catch (e: Exception) {
                Log.w(TAG, "could not save snapshot history", e)
            }
        }
    }

    /** Test / diagnostics: whether a successful restore has finished. */
    fun hasRestoredHistory(): Boolean = historyRestored

    /** One-shot move from the old cache JSON into SQLite. */
    private fun migrateLegacyHistoryJson() {
        if (!historyFile.isFile) return
        try {
            val text = historyFile.readText()
            if (text.isNotBlank() && text != "{}") {
                val live = try {
                    TrendingCore.exportHistory()
                } catch (_: Exception) {
                    "{}"
                }
                val merged = HistoryMerge.mergeJson(text, live)
                if (merged.isNotBlank() && merged != "{}") {
                    if (TrendingCore.importHistory(merged)) {
                        snapshots.replaceFromHistoryJson(merged)
                    }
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

    companion object {
        private const val TAG = "FeedCache"
        /**
         * Set only after a successful [restoreHistory] in this process.
         * [saveHistory] refuses to write until this is true.
         */
        @Volatile internal var historyRestored: Boolean = false
            private set
        private val historyLock = Any()
        @Volatile private var lastHistorySaveMs: Long = 0L
        private const val HISTORY_SAVE_MIN_MS = 15_000L

        /** Unit tests reset process-wide restore state between cases. */
        internal fun resetHistoryStateForTests() {
            synchronized(historyLock) {
                historyRestored = false
                lastHistorySaveMs = 0L
            }
        }
    }
}
