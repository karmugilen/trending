package app.karmugil.trending.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.karmugil.trending.MainActivity
import app.karmugil.trending.R
import app.karmugil.trending.core.FeedOptions
import app.karmugil.trending.core.SpikesInput
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.FeedCache
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.isMuted

/**
 * Home-screen widget listing the hottest breakout / rising posts from cached feeds.
 * Add via long-press home → Widgets → Trending → Breakouts.
 */
class BreakoutWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateOne(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            refreshAll(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "app.karmugil.trending.widget.BREAKOUT_REFRESH"

        fun refreshAll(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, BreakoutWidgetProvider::class.java))
            if (ids.isEmpty()) return
            ids.forEach { updateOne(app, manager, it) }
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(context.packageName, R.layout.breakout_widget)
            val open = PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)

            val rows = loadBreakouts(context).take(3)
            val rowIds = intArrayOf(R.id.widget_row1, R.id.widget_row2, R.id.widget_row3)
            if (rows.isEmpty()) {
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                rowIds.forEach { views.setViewVisibility(it, View.GONE) }
                views.setTextViewText(R.id.widget_updated, "")
            } else {
                views.setViewVisibility(R.id.widget_empty, View.GONE)
                rowIds.forEachIndexed { i, viewId ->
                    if (i < rows.size) {
                        views.setViewVisibility(viewId, View.VISIBLE)
                        views.setTextViewText(viewId, rows[i])
                    } else {
                        views.setViewVisibility(viewId, View.GONE)
                    }
                }
                views.setTextViewText(R.id.widget_updated, "live")
            }
            manager.updateAppWidget(id, views)
        }

        private fun loadBreakouts(context: Context): List<String> {
            return try {
                val cache = FeedCache(context)
                cache.restoreHistory()
                Slots.WIDGET_RESTORE.forEach { cache.restore(it) }

                val settings = SettingsStore.get(context).value
                val now = System.currentTimeMillis() / 1000
                val options = FeedOptions(
                    hideSpam = settings.hideSpam,
                    interests = settings.interests,
                    sensitivity = settings.sensitivity,
                )
                val inputs = Slots.WIDGET_BREAKOUTS.map { SpikesInput(it.slots, it.hours) }

                val fetchMax = if (settings.muted.isEmpty()) 3 else 20
                TrendingCore.breakouts(inputs, now, options, max = fetchMax)
                    .filterNot { isMuted(it, settings.muted) }
                    .take(3)
                    .map { story ->
                        val tag = when {
                            story.id.startsWith("gh:trending:") -> "Trending"
                            story.id.startsWith("gh:") -> "New"
                            else -> "HN"
                        }
                        val heat = if (story.heat >= 1) " · ${TrendingCore.fmtCompact(story.heat)}/h" else ""
                        "⚡ $tag · ${story.title}$heat"
                    }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
