package app.karmugil.trending.logic

import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Pure helpers for the once-a-day brief notification schedule.
 */
object DailyBrief {
    /** Unique WorkManager name for the periodic daily brief. */
    const val WORK_NAME = "trending-daily-brief"

    /** Notification channel id (also used by [app.karmugil.trending.notify.Notifier]). */
    const val CHANNEL_ID = "daily_brief"

    /** Notification id so each brief replaces the previous one. */
    const val NOTIFICATION_ID = 41001

    /**
     * Milliseconds from [nowMillis] until the next local clock time [hour]:[minute].
     * If that time today has already passed (or is exactly now), returns the delay to tomorrow.
     * Always at least 1 minute so WorkManager has a positive initial delay.
     */
    fun millisUntilNextRun(
        nowMillis: Long,
        hour: Int,
        minute: Int,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        cal.set(Calendar.HOUR_OF_DAY, h)
        cal.set(Calendar.MINUTE, m)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = cal.timeInMillis - nowMillis
        return delay.coerceAtLeast(TimeUnit.MINUTES.toMillis(1))
    }
}
