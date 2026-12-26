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

/**
 * One combined background job for alerts (and the breakout widget).
 * Skips network when the battery is low, but still evaluates alerts from
 * cached slots so notifications keep working.
 */
class WatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = SettingsStore.get(applicationContext).value
        if (!settings.notify) return Result.success()

        val cache = FeedCache(applicationContext)
        try {
            cache.restoreHistory()
        } catch (e: Exception) {
            Log.w("WatchWorker", "could not restore snapshot history", e)
        }

        val batteryLow = BatteryGate.isLow(applicationContext)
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

        if (!batteryLow) {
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
        } else {
            // Battery low: reuse disk slots so alerts still fire without a network poll.
            val watchSlots = buildList {
                if (settings.notifyHn) add(Slots.WATCH_HN)
                if (settings.notifyGh && settings.notifyBreaking) add(Slots.WATCH_GH)
                if (settings.notifyGh && settings.notifySecurity) add(Slots.WATCH_GH_SECURITY)
                if (settings.notifyGh && settings.interests.isNotEmpty()) add(Slots.WATCH_GH_INTERESTS)
            }
            for (slot in watchSlots) {
                if (cache.restore(slot)) slots.add(slot)
            }
        }

        if (slots.isNotEmpty()) {
            try {
                if (!batteryLow) {
                    cache.saveHistory()
                    slots.forEach { cache.save(it) }
                }
            } catch (e: Exception) {
                Log.w("WatchWorker", "could not save snapshots", e)
            }
            AlertCenter.get(applicationContext).check(slots)
            if (!batteryLow) {
                try {
                    app.karmugil.trending.widget.BreakoutWidgetProvider.refreshAll(applicationContext)
                } catch (_: Exception) {
                    // Widget update is best-effort.
                }
            }
            return Result.success()
        }
        return if (!batteryLow && attempts > 0 && ioFailures == attempts) Result.retry() else Result.success()
    }
}
