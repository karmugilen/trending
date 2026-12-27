package app.karmugil.trending.notify

import android.content.Context
import android.util.Log
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.logic.isMuted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

class AlertCenter private constructor(context: Context) {
    private val context = context.applicationContext
    private val mutex = Mutex()
    private val prefs = this.context.getSharedPreferences("alert_digest", Context.MODE_PRIVATE)

    /** True while the app is visible; the list itself is the notification then. */
    @Volatile private var onScreen = false

    fun setOnScreen(visible: Boolean) {
        onScreen = visible
        if (visible) Notifier.clearDigest(context)
    }

    suspend fun check(slots: List<String>): Int = try {
        mutex.withLock {
            val settings = SettingsStore.get(context).value
            if (!settings.notify || (!settings.notifyBreaking && !settings.notifySecurity && settings.interests.isEmpty())) {
                return@withLock 0
            }
            // Without permission nothing can be shown; leave the state alone so
            // these rows still notify once the user allows notifications.
            if (!Notifier.canPost(context)) return@withLock 0
            val stateFile = File(context.filesDir, "alert-state.json")
            val state = withContext(Dispatchers.IO) {
                try {
                    if (stateFile.exists()) stateFile.readText().also { JSONObject(it) } else ""
                } catch (e: Exception) {
                    Log.w(TAG, "could not read alert state", e)
                    ""
                }
            }
            val result = withContext(Dispatchers.Default) {
                TrendingCore.alerts(slots, settings.alertConfig(), state, System.currentTimeMillis() / 1000)
            }
            val now = System.currentTimeMillis() / 1000
            val plan = AlertPolicy.plan(
                alerts = result.alerts.filterNot { isMuted(it, settings.muted) },
                onScreen = onScreen,
                seen = settings.seen.toHashSet(),
                lastDigestSec = prefs.getLong(KEY_LAST_DIGEST, 0L),
                nowSec = now,
            )
            val nextState = AlertPolicy.release(result.state, plan.release)
            withContext(Dispatchers.IO) {
                val temp = File(context.filesDir, "alert-state.json.tmp")
                try {
                    temp.writeText(nextState)
                    if (!temp.renameTo(stateFile)) throw IOException("could not replace alert state")
                } finally {
                    temp.delete()
                }
            }
            val urgent = Notifier.postSecurity(context, plan.urgent)
            val bundled = Notifier.postDigest(context, plan.digest)
            if (bundled > 0) prefs.edit().putLong(KEY_LAST_DIGEST, now).apply()
            urgent + bundled
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "could not check alerts", e)
        0
    }

    companion object {
        private const val TAG = "AlertCenter"
        private const val KEY_LAST_DIGEST = "last_digest_sec"
        @Volatile private var instance: AlertCenter? = null

        fun get(context: Context): AlertCenter =
            instance ?: synchronized(this) {
                instance ?: AlertCenter(context).also { instance = it }
            }
    }
}
