package app.karmugil.trending.notify

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.karmugil.trending.data.Settings
import app.karmugil.trending.logic.DailyBrief
import java.util.concurrent.TimeUnit

object DailyBriefScheduler {
    private var lastApplied: Triple<Boolean, Int, Int>? = null
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    @Synchronized
    fun apply(context: Context, settings: Settings) {
        val next = Triple(settings.dailyBrief, settings.dailyBriefHour, settings.dailyBriefMinute)
        if (lastApplied == next) return
        val manager = WorkManager.getInstance(context.applicationContext)
        if (settings.dailyBrief) {
            val delay = DailyBrief.millisUntilNextRun(
                System.currentTimeMillis(),
                settings.dailyBriefHour,
                settings.dailyBriefMinute,
            )
            val request = PeriodicWorkRequestBuilder<DailyBriefWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(network)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            manager.enqueueUniquePeriodicWork(
                DailyBrief.WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            manager.cancelUniqueWork(DailyBrief.WORK_NAME)
        }
        lastApplied = next
    }
}
