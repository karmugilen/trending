package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class DailyBriefTest {
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun at(hour: Int, minute: Int, second: Int = 0, dayOffset: Int = 0): Long {
        val cal = Calendar.getInstance(utc).apply {
            set(2026, Calendar.MARCH, 15 + dayOffset, hour, minute, second)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    @Test
    fun sameDayWhenTargetIsLater() {
        val now = at(7, 0)
        val delay = DailyBrief.millisUntilNextRun(now, hour = 8, minute = 0, timeZone = utc)
        assertEquals(TimeUnit.HOURS.toMillis(1), delay)
    }

    @Test
    fun nextDayWhenTargetAlreadyPassed() {
        val now = at(9, 30)
        val delay = DailyBrief.millisUntilNextRun(now, hour = 8, minute = 0, timeZone = utc)
        val expected = at(8, 0, dayOffset = 1) - now
        assertEquals(expected, delay)
    }

    @Test
    fun nextDayWhenExactlyOnTarget() {
        val now = at(8, 0)
        val delay = DailyBrief.millisUntilNextRun(now, hour = 8, minute = 0, timeZone = utc)
        assertEquals(TimeUnit.DAYS.toMillis(1), delay)
    }

    @Test
    fun includesMinutes() {
        val now = at(8, 0)
        val delay = DailyBrief.millisUntilNextRun(now, hour = 8, minute = 15, timeZone = utc)
        assertEquals(TimeUnit.MINUTES.toMillis(15), delay)
    }

    @Test
    fun floorIsOneMinute() {
        val now = at(7, 59, 30)
        // Target 8:00 is 30s away; coerce to at least 1 minute.
        val delay = DailyBrief.millisUntilNextRun(now, hour = 8, minute = 0, timeZone = utc)
        assertTrue(delay >= TimeUnit.MINUTES.toMillis(1))
        assertEquals(TimeUnit.MINUTES.toMillis(1), delay)
    }

    @Test
    fun clampsInvalidClock() {
        val now = at(12, 0)
        val delay = DailyBrief.millisUntilNextRun(now, hour = 99, minute = -5, timeZone = utc)
        // hour→23, minute→0 → same day 23:00
        assertEquals(TimeUnit.HOURS.toMillis(11), delay)
    }
}
