package app.karmugil.trending

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.karmugil.trending.data.Backup
import app.karmugil.trending.data.SavedStore
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.data.ThemeMode
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.briefingUnreadCount
import app.karmugil.trending.notify.Notifier
import app.karmugil.trending.notify.WatchScheduler
import app.karmugil.trending.ui.AppNavShell
import app.karmugil.trending.ui.AppTab
import app.karmugil.trending.ui.OnboardingScreen
import app.karmugil.trending.ui.RadarScreen
import app.karmugil.trending.ui.SavedScreen
import app.karmugil.trending.ui.SettingsScreen
import app.karmugil.trending.ui.TrendingActions
import app.karmugil.trending.ui.TrendingScreen
import app.karmugil.trending.ui.TrendingTheme
import app.karmugil.trending.ui.isDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val model: TrendingViewModel by viewModels()
    private val store by lazy { SettingsStore.get(this) }
    private val savedStore by lazy { SavedStore.get(this) }
    private var notificationsAllowed by mutableStateOf(false)

    private var backupBusy by mutableStateOf(false)
    private var backupMessage by mutableStateOf<String?>(null)
    private var backupIsError by mutableStateOf(false)
    private var pendingRestore by mutableStateOf<Backup.Payload?>(null)

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsAllowed = canNotify()
        if (granted) {
            WatchScheduler.checkNow(this)
        } else if (Build.VERSION.SDK_INT >= 33 && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            // Denied for good; only system settings can turn it back on.
            openNotificationSettings()
        }
    }

    private val createBackupFile = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) exportBackup(uri)
    }

    private val openBackupFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) inspectBackup(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by store.flow.collectAsState()
            val ui by model.ui.collectAsState()
            val saved by savedStore.flow.collectAsState()
            val briefing by model.briefing.collectAsState()
            val briefingLoading by model.briefingLoading.collectAsState()
            val dark = isDarkTheme(settings)
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            TrendingTheme(settings) {
                if (!settings.onboarded) {
                    OnboardingScreen(
                        onFinished = { result ->
                            store.update {
                                it.copy(
                                    onboarded = true,
                                    interests = if (result.interests.isEmpty()) it.interests else result.interests,
                                    showWorld = result.showWorld,
                                    showHn = result.showHn,
                                    showTrending = result.showTrending,
                                    showTrendshift = result.showTrendshift,
                                    showNew = result.showNew,
                                    showSpikes = result.showSpikes,
                                )
                            }
                            model.ensureVisibleTab(store.value)
                            WatchScheduler.apply(this@MainActivity, store.value)
                        },
                    )
                    return@TrendingTheme
                }

                var tabName by rememberSaveable { mutableStateOf(AppTab.FEED.name) }
                val tab = remember(tabName) {
                    AppTab.entries.firstOrNull { it.name == tabName } ?: AppTab.FEED
                }
                var feedScrollToTopSignal by rememberSaveable { mutableIntStateOf(0) }
                var alertsScrollSignal by rememberSaveable { mutableIntStateOf(0) }
                val stateHolder = rememberSaveableStateHolder()

                // Back from any other tab returns to Feed; Back on Feed leaves the app.
                BackHandler(enabled = tab != AppTab.FEED) {
                    tabName = AppTab.FEED.name
                }

                // Load Radar when opened and when returning to it while stale.
                LaunchedEffect(tab) {
                    if (tab == AppTab.RADAR) {
                        model.ensureBriefingFresh()
                    }
                }
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, tab) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME && tab == AppTab.RADAR) {
                            model.ensureBriefingFresh()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val seenSet = remember(ui.seen) { ui.seen.toHashSet() }
                val radarCount = remember(briefing, seenSet) {
                    briefingUnreadCount(briefing, seenSet)
                }

                AppNavShell(
                    selected = tab,
                    radarCount = radarCount,
                    onSelect = { next ->
                        if (next == AppTab.FEED && tab == AppTab.FEED) {
                            feedScrollToTopSignal++
                        } else {
                            tabName = next.name
                        }
                    },
                ) { navBarPadding ->
                    stateHolder.SaveableStateProvider(tab.name) {
                        when (tab) {
                            AppTab.RADAR -> RadarScreen(
                                briefing = briefing,
                                loading = briefingLoading,
                                nowSec = ui.nowSec,
                                seen = ui.seen,
                                bottomBarPadding = navBarPadding,
                                onOpen = { story -> model.markSeen(story.id); openUrl(story.url) },
                                onOpenThread = { story -> model.markSeen(story.id); openUrl(story.talk) },
                                onToggleSave = { story -> savedStore.toggle(story, ui.nowSec) },
                                isSaved = { id -> saved.any { it.story.id == id } },
                                onMarkCaughtUp = model::markBriefingCaughtUp,
                                onRefresh = { model.loadBriefing() },
                            )

                            AppTab.SAVED -> SavedScreen(
                                saved = saved,
                                seen = ui.seen,
                                swipeActions = settings.swipeActions,
                                nowSec = ui.nowSec,
                                bottomBarPadding = navBarPadding,
                                onOpen = { story -> model.markSeen(story.id); openUrl(story.url) },
                                onOpenThread = { story -> model.markSeen(story.id); openUrl(story.talk) },
                                onShare = ::share,
                                onRemove = { story -> savedStore.toggle(story, ui.nowSec) },
                                onRestore = savedStore::restore,
                            )

                            AppTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                notificationsAllowed = notificationsAllowed,
                                bottomBarPadding = navBarPadding,
                                alertsScrollSignal = alertsScrollSignal,
                                backupBusy = backupBusy,
                                backupMessage = backupMessage,
                                backupIsError = backupIsError,
                                onChange = store::update,
                                onRequestNotifications = ::requestNotifications,
                                onTestNotification = {
                                    if (canNotify()) Notifier.postTest(this@MainActivity) else requestNotifications()
                                },
                                onCheckNow = {
                                    WatchScheduler.checkNow(this@MainActivity)
                                    Toast.makeText(this@MainActivity, "Checking for trending news…", Toast.LENGTH_SHORT).show()
                                },
                                onBackup = ::launchBackupPicker,
                                onRestore = ::launchRestorePicker,
                            )

                            AppTab.FEED -> {
                                // merge: pass to TrendingScreen
                                @Suppress("UNUSED_VARIABLE")
                                val bottomBarPadding: Dp = navBarPadding
                                // merge: pass to TrendingScreen
                                @Suppress("UNUSED_VARIABLE")
                                val scrollToTopSignal: Int = feedScrollToTopSignal
                                // merge: pass to TrendingScreen
                                @Suppress("UNUSED_VARIABLE")
                                val compactCards: Boolean = settings.compactCards
                                // merge: pass to TrendingScreen
                                @Suppress("UNUSED_VARIABLE")
                                val swipeActions: Boolean = settings.swipeActions
                                // merge: pass to TrendingScreen
                                @Suppress("UNUSED_VARIABLE")
                                val showMovers: Boolean = settings.showMovers
                                // merge: pass to TrendingScreen
                                @Suppress("UNUSED_VARIABLE")
                                val onShowMovers: (Boolean) -> Unit = { show ->
                                    store.update { it.copy(showMovers = show) }
                                }
                                // merge: pass to TrendingScreen (TrendingActions.onMute / onUnmute)
                                @Suppress("UNUSED_VARIABLE")
                                val onMute: (String) -> Unit = model::mute
                                // merge: pass to TrendingScreen (TrendingActions.onMute / onUnmute)
                                @Suppress("UNUSED_VARIABLE")
                                val onUnmute: (String) -> Unit = model::unmute

                                TrendingScreen(
                                    ui = ui,
                                    notifying = settings.notify && notificationsAllowed,
                                    chartStyle = settings.chartStyle,
                                    chartMethod = settings.chartMethod,
                                    saved = remember(saved) { saved.mapTo(HashSet()) { it.story.id } },
                                    hasInterests = settings.interests.isNotEmpty(),
                                    interests = settings.interests,
                                    feedVisibility = settings.feedVisibility(),
                                    actions = TrendingActions(
                                        onSource = model::selectSource,
                                        onMode = model::selectMode,
                                        onHours = model::selectHours,
                                        onRefresh = model::refresh,
                                        onQuery = model::setQuery,
                                        onShowMore = model::showMore,
                                        onOpen = { url, id ->
                                            model.markSeen(id)
                                            openUrl(url)
                                        },
                                        onShare = ::share,
                                        onCopy = ::copyLink,
                                        onMarkSeen = model::markSeen,
                                        onMarkUnseen = model::markUnseen,
                                        onClearSeen = model::clearSeen,
                                        onRestoreSeen = model::restoreSeen,
                                        onSettings = { tabName = AppTab.SETTINGS.name },
                                        onNotificationSettings = {
                                            alertsScrollSignal++
                                            tabName = AppTab.SETTINGS.name
                                        },
                                        onFilter = model::selectFilter,
                                        onTopic = model::toggleTopic,
                                        onLang = model::toggleLang,
                                        onClearNarrowing = model::clearNarrowing,
                                        onRadar = {
                                            model.ensureBriefingFresh()
                                            tabName = AppTab.RADAR.name
                                        },
                                        onGhOfficial = model::selectGhOfficial,
                                        onFeed = model::selectFeed,
                                        onSpikesView = model::selectSpikesView,
                                        onSpikesWord = model::pickSpikesWord,
                                        onSpikesCreatedWithin = model::selectSpikesCreatedWithin,
                                        onSpikesSource = model::selectSpikesSource,
                                        onToggleSaved = { story -> savedStore.toggle(story, System.currentTimeMillis() / 1000) },
                                        onSaved = { tabName = AppTab.SAVED.name },
                                        onDiscussions = model::discussions,
                                        onAddInterest = model::addInterestKeyword,
                                        onRemoveInterest = model::removeInterestKeyword,
                                    ),
                                )
                            }
                        }
                    }
                }

                val restorePayload = pendingRestore
                if (restorePayload != null) {
                    AlertDialog(
                        onDismissRequest = { pendingRestore = null },
                        title = { Text("Restore backup?") },
                        text = { Text(restorePayload.summary().describe()) },
                        confirmButton = {
                            Button(
                                onClick = {
                                    applyRestore(restorePayload)
                                    pendingRestore = null
                                },
                            ) {
                                Text("Restore")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingRestore = null }) {
                                Text("Cancel")
                            }
                        },
                    )
                }
            }
        }
        // After composition so Custom Tabs / browser open reliably from a cold start.
        handleNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        model.onStart()
    }

    override fun onResume() {
        super.onResume()
        // The user may have changed the permission in system settings.
        notificationsAllowed = canNotify()
    }

    override fun onStop() {
        model.onStop()
        super.onStop()
    }

    private fun launchBackupPicker() {
        val filename = "trending-backup-${LocalDate.now()}.json"
        try {
            createBackupFile.launch(filename)
        } catch (_: ActivityNotFoundException) {
            backupMessage = "No file picker is available on this device."
            backupIsError = true
        }
    }

    private fun launchRestorePicker() {
        try {
            openBackupFile.launch(arrayOf("application/json", "text/plain", "*/*"))
        } catch (_: ActivityNotFoundException) {
            backupMessage = "No file picker is available on this device."
            backupIsError = true
        }
    }

    private fun exportBackup(uri: Uri) {
        backupBusy = true
        backupMessage = null
        backupIsError = false
        val snapshotSettings = store.value
        val snapshotSaved = savedStore.flow.value
        lifecycleScope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    val json = Backup.encode(snapshotSettings, snapshotSaved)
                    val out = contentResolver.openOutputStream(uri, "wt")
                        ?: return@withContext "Could not open the chosen file for writing."
                    out.use { stream ->
                        stream.write(json.toByteArray(StandardCharsets.UTF_8))
                        stream.flush()
                    }
                    null
                } catch (_: Exception) {
                    "Could not write the backup file."
                }
            }
            backupBusy = false
            if (error == null) {
                backupMessage = "Backup saved."
                backupIsError = false
                Toast.makeText(this@MainActivity, "Backup saved", Toast.LENGTH_SHORT).show()
            } else {
                backupMessage = error
                backupIsError = true
            }
        }
    }

    private fun inspectBackup(uri: Uri) {
        backupBusy = true
        backupMessage = null
        backupIsError = false
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val bytes = readUriCapped(uri, Backup.MAX_BYTES)
                        ?: return@withContext Backup.DecodeResult.Error("Backup file is too large (limit is 10 MB).")
                    Backup.decode(bytes)
                } catch (_: Exception) {
                    Backup.DecodeResult.Error("Could not read the selected file.")
                }
            }
            backupBusy = false
            when (result) {
                is Backup.DecodeResult.Ok -> {
                    pendingRestore = result.payload
                }
                is Backup.DecodeResult.Error -> {
                    backupMessage = result.message
                    backupIsError = true
                }
            }
        }
    }

    /** Read up to [maxBytes] from [uri]; returns null if the file exceeds [maxBytes]. */
    private fun readUriCapped(uri: Uri, maxBytes: Int): ByteArray? {
        val stream = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open input stream")
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }

    private fun applyRestore(payload: Backup.Payload) {
        val merged = Backup.merge(store.value, savedStore.flow.value, payload)
        store.update { merged.settings }
        savedStore.restore(merged.saved)
        model.onBackupRestored(store.value)
        WatchScheduler.apply(this, store.value)
        backupMessage = "Backup restored."
        backupIsError = false
        Toast.makeText(this, "Backup restored", Toast.LENGTH_SHORT).show()
    }

    /** Mark the story as read (dims the feed row) and open its link when a notification was tapped. */
    private fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val id = intent.getStringExtra(Notifier.EXTRA_STORY_ID)
        val url = intent.getStringExtra(Notifier.EXTRA_OPEN_URL)
        if (id.isNullOrBlank() && url.isNullOrBlank()) return
        intent.removeExtra(Notifier.EXTRA_STORY_ID)
        intent.removeExtra(Notifier.EXTRA_OPEN_URL)
        if (!id.isNullOrBlank()) {
            model.markSeen(id)
            NotificationManagerCompat.from(this).cancel(id.hashCode())
        }
        if (!url.isNullOrBlank()) openUrl(url)
    }

    private fun canNotify(): Boolean {
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestNotifications() {
        when {
            canNotify() -> notificationsAllowed = true
            Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> openNotificationSettings()
        }
    }

    private fun openNotificationSettings() {
        val intent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Turn on notifications for Trending in system settings", Toast.LENGTH_LONG).show()
        }
    }

    private fun share(story: Story) {
        val text = if (story.talk.isNotEmpty() && story.talk != story.url && story.id.startsWith("hn:")) {
            "${story.title}\n${story.url}\n\nDiscussion: ${story.talk}"
        } else {
            "${story.title}\n${story.url}"
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, story.title)
            .putExtra(Intent.EXTRA_TEXT, text)
        try {
            startActivity(Intent.createChooser(send, "Share"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No app can share this", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyLink(story: Story) {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(story.title, story.url))
        // Android 13+ shows its own confirmation.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show()
    }

    private fun openUrl(url: String) {
        val uri = Uri.parse(url)
        if (store.value.openInApp) {
            val scheme = if (darkNow()) CustomTabsIntent.COLOR_SCHEME_DARK else CustomTabsIntent.COLOR_SCHEME_LIGHT
            try {
                CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .setColorScheme(scheme)
                    .setUrlBarHidingEnabled(true)
                    .build()
                    .launchUrl(this, uri)
                return
            } catch (_: ActivityNotFoundException) {
                // No browser with Custom Tabs; fall through to any app that can open it.
            }
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show()
        }
    }

    /** [isDarkTheme] outside composition, for the Custom Tab colors. */
    private fun darkNow(): Boolean = when (store.value.themeMode) {
        ThemeMode.SYSTEM ->
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.BLACK -> true
    }
}
