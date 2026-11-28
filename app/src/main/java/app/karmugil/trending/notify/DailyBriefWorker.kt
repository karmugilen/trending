package app.karmugil.trending.notify

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.karmugil.trending.core.FeedOptions
import app.karmugil.trending.core.SpikesInput
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.FeedCache
import app.karmugil.trending.data.FeedClient
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.Story
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Once a day: refresh HN + GitHub Trending when possible, then post an InboxStyle
 * brief with the top 5 breakout stories. Falls back to cached slots when offline.
 */
class DailyBriefWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = SettingsStore.get(applicationContext).value
        if (!settings.dailyBrief) return Result.success()
        if (!Notifier.canPost(applicationContext)) return Result.success()

        val cache = FeedCache(applicationContext)
        val now = System.currentTimeMillis() / 1000
        val dayAgo = now - 24 * 3600
        var attempts = 0
        var ioFailures = 0

        suspend fun fetch(slot: String, source: Source, origin: Long, url: () -> String) {
            attempts++
            try {
                val body = FeedClient.shared.fetch(url())
                TrendingCore.ingest(slot, source, origin, now, body, append = false)
                cache.save(slot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is IOException) ioFailures++
                Log.w(TAG, "could not fetch $slot", e)
            }
        }

        // Prefer fresh HN + official GitHub Trending (daily); cache fills gaps.
        fetch(Slots.WATCH_HN, Source.HN, dayAgo) { TrendingCore.hnUrl(dayAgo) }
        val trendingSlot = Slots.key(Source.GH, 1, official = true)
        val trendingOrigin = TrendingCore.window(now, 1).origin
        fetch(trendingSlot, Source.GH, trendingOrigin) {
            "https://github.com/trending?since=${Slots.officialSince(1)}"
        }

        Slots.WIDGET_RESTORE.forEach { cache.restore(it) }
        cache.restore(Slots.WATCH_HN)

        val options = FeedOptions(
            hideSpam = settings.hideSpam,
            interests = settings.interests,
            sensitivity = settings.sensitivity,
        )
        val inputs = buildList {
            add(SpikesInput(listOf(Slots.WATCH_HN, Slots.key(Source.HN, 24)), 24))
            addAll(Slots.WIDGET_BREAKOUTS.map { SpikesInput(it.slots, it.hours) })
        }

        val stories: List<Story> = try {
            TrendingCore.breakouts(inputs, now, options, max = 5)
        } catch (e: Exception) {
            Log.w(TAG, "breakouts failed", e)
            emptyList()
        }

        Notifier.postDailyBrief(applicationContext, stories)

        return if (attempts > 0 && ioFailures == attempts && stories.isEmpty()) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    private companion object {
        const val TAG = "DailyBriefWorker"
    }
}
