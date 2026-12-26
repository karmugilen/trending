package app.karmugil.trending.notify

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * Whether the device is in a low-battery state where background network
 * polls should pause. Alerts can still run against already-cached slots.
 * Charging (or full) is never treated as low.
 */
object BatteryGate {
    /** System battery-low broadcast, or charge at or below [LOW_PERCENT] while not charging. */
    fun isLow(context: Context): Boolean {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return false
        val status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = isChargingStatus(status)
        if (sticky.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false) && !charging) return true
        val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return isLow(percent(level, scale), charging)
    }

    /** Percent from sticky battery extras; null when level is missing. */
    fun percent(level: Int, scale: Int): Int? {
        if (level < 0) return null
        val s = scale.coerceAtLeast(1)
        return level * 100 / s
    }

    fun isChargingStatus(status: Int): Boolean =
        status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

    /** Low only when not charging and percent is known and at or below [LOW_PERCENT]. */
    fun isLow(pct: Int?, charging: Boolean): Boolean =
        !charging && pct != null && pct <= LOW_PERCENT

    @Deprecated("Use isLow(pct, charging)", ReplaceWith("isLow(pct, charging = false)"))
    fun isLowPercent(pct: Int?): Boolean = isLow(pct, charging = false)

    const val LOW_PERCENT = 15
}
