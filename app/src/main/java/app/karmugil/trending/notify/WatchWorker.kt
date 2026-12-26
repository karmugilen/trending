package app.karmugil.trending.notify

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.karmugil.trending.core.GhQuery
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.FeedCache
import app.karmugil.trending.data.FeedClient
import app.karmugil.trending.data.HttpStatusException
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.Source
import kotlinx.coroutines.CancellationException
import java.io.IOException

class WatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = SettingsStore.get(applicationContext).value
        if (!settings.notify) return Result.success()

        val cache = FeedCache(applicationContext)
        // Load prior score snapshots so ingest can append velocity history.
        try {
            cache.restoreHistory()
        } catch (e: Exception) {
            Log.w("WatchWorker", "could not restore snapshot history", e)
        }

        val now = System.currentTimeMillis() / 1000
        val dayAgo = now - 24 * 3600
        val threeDaysAgo = now - 72 * 3600
        val slots = mutableListOf<String>()
        var attempts = 0
        var ioFailures = 0
        var githubPaused = false

        suspend fun fetch(slot: String, source: Source, origin: Long, url: () -> String) {
            if (source == Source.GH && githubPaused) return
            attempts++
            try {
                val body = FeedClient.shared.fetch(url())
                TrendingCore.ingest(slot, source, origin, now, body, append = false)
                slots.add(slot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val limited = source == Source.GH && e is HttpStatusException && (e.code == 403 || e.code == 429)
                if (limited) {
                    githubPaused = true
                } else if (e is IOException) {
                    ioFailures++
                }
                Log.w("WatchWorker", "could not fetch $slot", e)
            }
        }

        if (settings.notifyHn) {
            fetch(Slots.WATCH_HN, Source.HN, dayAgo) { TrendingCore.hnUrl(dayAgo) }
        }
        if (settings.notifyGh && settings.notifyBreaking) {
            fetch(Slots.WATCH_GH, Source.GH, dayAgo) { TrendingCore.ghUrl(GhQuery.NEW_REPOS, dayAgo) }
        }
        if (settings.notifyGh && settings.notifySecurity) {
            fetch(Slots.WATCH_GH_SECURITY, Source.GH, threeDaysAgo) { TrendingCore.ghUrl(GhQuery.SECURITY, threeDaysAgo) }
        }
        if (settings.notifyGh && settings.interests.isNotEmpty()) {
            fetch(Slots.WATCH_GH_INTERESTS, Source.GH, threeDaysAgo) {
                TrendingCore.ghUrl(GhQuery.INTERESTS, threeDaysAgo, settings.interests)
            }
        }

        if (slots.isNotEmpty()) {
            // Persist score snapshots from this poll (Rising velocity + charts).
            try {
                cache.saveHistory()
                slots.forEach { cache.save(it) }
            } catch (e: Exception) {
                Log.w("WatchWorker", "could not save snapshots", e)
            }
            AlertCenter.get(applicationContext).check(slots)
            try {
                app.karmugil.trending.widget.BreakoutWidgetProvider.refreshAll(applicationContext)
            } catch (_: Exception) {
                // Widget update is best-effort.
            }
            return Result.success()
        }
        return if (attempts > 0 && ioFailures == attempts) Result.retry() else Result.success()
    }
}
