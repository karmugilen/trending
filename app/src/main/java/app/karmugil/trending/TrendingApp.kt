package app.karmugil.trending

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.work.WorkManager
import app.karmugil.trending.data.FeedClient
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.notify.Notifier
import app.karmugil.trending.notify.WatchScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class TrendingApp : Application() {
    @Volatile private var activeModel: TrendingViewModel? = null

    override fun onCreate() {
        super.onCreate()
        FeedClient.init(cacheDir)
        Notifier.createChannels(this)
        // Drop any leftover daily-brief WorkManager jobs from older builds.
        WorkManager.getInstance(this).cancelUniqueWork("trending-daily-brief")
        scope.launch {
            val store = SettingsStore.get(this@TrendingApp)
            store.flow.map { it.notify to it.intervalMin }.distinctUntilChanged().collect {
                WatchScheduler.apply(this@TrendingApp, store.value)
            }
        }
    }

    /** ViewModel registers so [onTrimMemory] can drop session caches. */
    fun attachViewModel(model: TrendingViewModel) {
        activeModel = model
    }

    fun detachViewModel(model: TrendingViewModel) {
        if (activeModel === model) activeModel = null
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            FeedClient.shared.trimMemory()
            activeModel?.trimMemory()
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
