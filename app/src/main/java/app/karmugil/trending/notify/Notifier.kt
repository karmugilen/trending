package app.karmugil.trending.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.karmugil.trending.MainActivity
import app.karmugil.trending.R
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.Alert
import app.karmugil.trending.logic.AlertKind
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.formatPointsLong
import app.karmugil.trending.logic.formatStars

object Notifier {
    const val EXTRA_STORY_ID = "story_id"
    const val EXTRA_OPEN_URL = "open_url"

    private const val CHANNEL_DIGEST = "digest"
    private const val CHANNEL_SECURITY = "security_quiet"
    private const val DIGEST_ID = 41
    private const val DIGEST_TIMEOUT_MS = 12 * 3600 * 1000L
    private const val COLOR = 0xFFE68E0D.toInt()
    private const val INTENT_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                // Quiet: no sound and no pop-up over other apps.
                NotificationChannel(CHANNEL_DIGEST, "Trending digest", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_SECURITY, "Security alerts", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
        // Channels from older builds popped up once per story; deleting one also clears its notifications.
        listOf("daily_brief", "breaking", "security", "interests").forEach(manager::deleteNotificationChannel)
    }

    /** True when the app may show notifications right now. */
    fun canPost(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** One notification per security alert. Returns how many were shown. */
    fun postSecurity(context: Context, alerts: List<Alert>): Int {
        if (alerts.isEmpty() || !canPost(context)) return 0
        createChannels(context)
        val now = System.currentTimeMillis() / 1000
        return alerts.count { alert ->
            val detail = listOf(alert.title, alert.blurb, stats(alert, now)).filter { it.isNotBlank() }
            val builder = base(context, CHANNEL_SECURITY)
                .setContentTitle(title(alert))
                .setContentText(alert.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail.joinToString("\n\n")))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setGroup("trending.security")
                .setContentIntent(openIntent(context, alert.id, alert.id, alert.url))
            if (alert.source == Source.HN && alert.talk.isNotBlank()) {
                builder.addAction(0, "Discussion", openIntent(context, "${alert.id}:comments", alert.id, alert.talk))
            }
            notify(context, alert.id.hashCode(), builder)
        }
    }

    /** One silent notification for everything else; a newer digest replaces the old one. */
    fun postDigest(context: Context, alerts: List<Alert>): Int {
        if (alerts.isEmpty() || !canPost(context)) return 0
        createChannels(context)
        val now = System.currentTimeMillis() / 1000
        val builder = base(context, CHANNEL_DIGEST)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setTimeoutAfter(DIGEST_TIMEOUT_MS)
        val only = alerts.singleOrNull()
        if (only != null) {
            builder.setContentTitle(only.title)
                .setContentText("${title(only)} · ${stats(only, now)}")
                .setContentIntent(openIntent(context, only.id, only.id, only.url))
        } else {
            val style = NotificationCompat.InboxStyle()
            alerts.forEach { style.addLine(it.title) }
            builder.setContentTitle("${alerts.size} stories worth a look")
                .setContentText(alerts.joinToString(" · ") { it.title })
                .setStyle(style)
                .setContentIntent(openIntent(context, "digest", storyId = null, url = null))
        }
        return if (notify(context, DIGEST_ID, builder)) alerts.size else 0
    }

    /** The stories are on screen now, so the digest has done its job. */
    fun clearDigest(context: Context) = NotificationManagerCompat.from(context).cancel(DIGEST_ID)

    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder): Boolean = try {
        NotificationManagerCompat.from(context).notify(id, builder.build())
        true
    } catch (_: SecurityException) {
        // Permission can change between the check and notify.
        false
    }

    private fun stats(alert: Alert, now: Long): String = listOf(
        if (alert.source == Source.HN) formatPointsLong(alert.score) else formatStars(alert.score),
        "${TrendingCore.fmtCompact(alert.heat)} per hour",
        TrendingCore.fmtAgo(alert.t, now),
    ).joinToString(" · ")

    fun postTest(context: Context) {
        val now = System.currentTimeMillis() / 1000
        postDigest(
            context,
            listOf(
                Alert(
                    id = "notification-preview",
                    kind = AlertKind.BREAKING,
                    source = Source.HN,
                    title = "A new project is taking off on Hacker News",
                    url = "https://news.ycombinator.com/",
                    talk = "https://news.ycombinator.com/",
                    score = 128.0,
                    extra = 32.0,
                    heat = 85.0,
                    t = now - 90 * 60,
                    reason = "85 per hour",
                    blurb = "This is how your Trending alerts will look.",
                    meta = "",
                ),
            ),
        )
    }

    private fun base(context: Context, channel: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_trending)
            .setColor(COLOR)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)

    private fun title(alert: Alert): String {
        val source = if (alert.source == Source.HN) "Hacker News" else "GitHub"
        return when (alert.kind) {
            AlertKind.BREAKING -> "Rising fast on $source"
            AlertKind.SECURITY -> {
                // "security" is the generic label; a CVE id or "RCE" says more.
                val what = alert.reason.takeIf { it.isNotBlank() && it != "security" }
                if (what != null) "Security · $what · $source" else "Security alert on $source"
            }
            AlertKind.INTEREST -> "Matches “${alert.reason}” on $source"
        }
    }

    /**
     * Opens [MainActivity] so the tap can mark [storyId] as read (dims the row)
     * and optionally launch [url] in the browser / Custom Tab.
     */
    private fun openIntent(
        context: Context,
        key: String,
        storyId: String?,
        url: String?,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("${context.packageName}.notification.$key")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (!storyId.isNullOrBlank()) intent.putExtra(EXTRA_STORY_ID, storyId)
        if (!url.isNullOrBlank()) intent.putExtra(EXTRA_OPEN_URL, url)
        return PendingIntent.getActivity(context, key.hashCode(), intent, INTENT_FLAGS)
    }
}
