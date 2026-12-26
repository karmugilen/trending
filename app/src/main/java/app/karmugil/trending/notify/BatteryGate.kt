package app.karmugil.trending.notify

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * Whether the device is in a low-battery state where background network
 * polls should pause. Alerts can still run against already-cached slots.
 */
object BatteryGate {
    /** System battery-low broadcast, or charge at or below [LOW_PERCENT]. */
    fun isLow(context: Context): Boolean {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return false
        if (sticky.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false)) return true
        val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return isLowPercent(percent(level, scale))
    }

    /** Percent from sticky battery extras; null when level is missing. */
    fun percent(level: Int, scale: Int): Int? {
        if (level < 0) return null
        val s = scale.coerceAtLeast(1)
        return level * 100 / s
    }

    fun isLowPercent(pct: Int?): Boolean = pct != null && pct <= LOW_PERCENT

    const val LOW_PERCENT = 15
}
