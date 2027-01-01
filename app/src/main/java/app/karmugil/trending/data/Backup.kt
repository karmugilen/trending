package app.karmugil.trending.data

import app.karmugil.trending.logic.ChartMethod
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.MAX_MUTED
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.normalizeHours
import app.karmugil.trending.logic.normalizeMinForks
import app.karmugil.trending.logic.normalizeMute
import app.karmugil.trending.session.SeenMarks
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.charset.StandardCharsets

/**
 * Pure JSON backup encode, decode, validation, and merge for Trending.
 *
 * Format version 1 is a single readable JSON object containing:
 * - format ("trending-backup"), version (1), exportedAtSec
 * - settings (all user preferences, never forcing onboarded=false on restore)
 * - interests, mutes, stack
 * - saved (full saved stories with savedAt)
 * - readMarks (seen story IDs)
 */
object Backup {
    const val FORMAT = "trending-backup"
    const val VERSION = 1
    const val MAX_BYTES = 10 * 1024 * 1024 // 10 MB
    private const val MAX_SAVED = 500
    private const val MAX_SEEN = SeenMarks.MAX_SEEN
    private const val MAX_INTERESTS = 12

    data class Payload(
        val version: Int = VERSION,
        val exportedAtSec: Long,
        val settings: Settings,
        val interests: List<String>,
        val mutes: List<String>,
        val stack: List<String>,
        val saved: List<Saved>,
        val readMarks: List<String>,
    ) {
        fun summary(): Summary = Summary(
            savedCount = saved.size,
            readMarksCount = readMarks.size,
            interestsCount = interests.size,
            mutesCount = mutes.size,
            stackCount = stack.size,
        )
    }

    data class Summary(
        val savedCount: Int,
        val readMarksCount: Int,
        val interestsCount: Int,
        val mutesCount: Int,
        val stackCount: Int,
    ) {
        /** Short plain-language summary for the restore confirmation dialog. */
        fun describe(): String {
            val parts = listOf(
                plural(savedCount, "saved story", "saved stories"),
                plural(readMarksCount, "read mark", "read marks"),
                plural(interestsCount, "interest", "interests"),
                plural(mutesCount, "mute", "mutes"),
                plural(stackCount, "stack item", "stack items"),
            )
            return "Contains ${parts.joinToString(", ")}.\n\nSaved stories and read marks will be merged. Settings will be replaced."
        }
    }

    sealed class DecodeResult {
        data class Ok(val payload: Payload) : DecodeResult()
        data class Error(val message: String) : DecodeResult()
    }

    data class MergedState(
        val settings: Settings,
        val saved: List<Saved>,
    )

    /** Encode current app state into a pretty-printed, readable JSON string. */
    fun encode(
        settings: Settings,
        saved: List<Saved>,
        exportedAtSec: Long = System.currentTimeMillis() / 1000L,
    ): String {
        val settingsJson = JSONObject()
            .put("themeMode", settings.themeMode.key)
            .put("palette", settings.palette)
            .put("dynamicColor", settings.dynamicColor)
            .put("compactCards", settings.compactCards)
            .put("reduceMotion", settings.reduceMotion)
            .put("swipeActions", settings.swipeActions)
            .put("showMovers", settings.showMovers)
            .put("hideSpam", settings.hideSpam)
            .put("chartStyle", settings.chartStyle.key)
            .put("chartMethod", settings.chartMethod.key)
            .put("openInApp", settings.openInApp)
            .put("notify", settings.notify)
            .put("notifyBreaking", settings.notifyBreaking)
            .put("notifySecurity", settings.notifySecurity)
            .put("sensitivity", settings.sensitivity)
            .put("intervalMin", settings.intervalMin)
            .put("notifyHn", settings.notifyHn)
            .put("notifyGh", settings.notifyGh)
            .put("showWorld", settings.showWorld)
            .put("showHn", settings.showHn)
            .put("showTrending", settings.showTrending)
            .put("showTrendshift", settings.showTrendshift)
            .put("showNew", settings.showNew)
            .put("ghSource", settings.ghSource.key)
            .put("ghSort", settings.ghSort.key)
            .put("ghMinForks", settings.ghMinForks)
            .put("source", settings.source.key)
            .put("mode", settings.mode.key)
            .put("hours", settings.hours)
            .put("ghOfficial", settings.ghOfficial)
            .put("spikes", settings.spikes)
            .put("world", settings.world)
            .put("trendshift", settings.trendshift)
            .put("tabs", settings.tabs)
            .put("onboarded", settings.onboarded)

        val savedArray = JSONArray()
        for ((story, savedAt) in saved) {
            savedArray.put(
                JSONObject()
                    .put("id", story.id)
                    .put("title", story.title)
                    .put("url", story.url)
                    .put("talk", story.talk)
                    .put("score", story.score)
                    .put("extra", story.extra)
                    .put("meta", story.meta)
                    .put("blurb", story.blurb)
                    .put("t", story.t)
                    .put("flags", story.flags)
                    .put("tag", story.tag)
                    .put("domain", story.domain)
                    .put("savedAt", savedAt),
            )
        }

        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAtSec", exportedAtSec)
            .put("settings", settingsJson)
            .put("interests", JSONArray(settings.interests))
            .put("mutes", JSONArray(settings.muted))
            .put("stack", JSONArray(settings.stackDependencies))
            .put("saved", savedArray)
            .put("readMarks", JSONArray(settings.seen))

        return root.toString(2)
    }

    /** Decode and strictly validate raw backup bytes (enforcing the 10 MB cap). */
    fun decode(bytes: ByteArray): DecodeResult {
        if (bytes.size > MAX_BYTES) {
            return DecodeResult.Error("Backup file is too large (limit is 10 MB).")
        }
        if (bytes.isEmpty()) {
            return DecodeResult.Error("Backup file is empty.")
        }
        val text = String(bytes, StandardCharsets.UTF_8)
        return decode(text)
    }

    /** Decode and strictly validate a JSON backup string. Unknown fields are ignored. */
    fun decode(text: String): DecodeResult {
        if (text.toByteArray(StandardCharsets.UTF_8).size > MAX_BYTES) {
            return DecodeResult.Error("Backup file is too large (limit is 10 MB).")
        }
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return DecodeResult.Error("Backup file is empty.")
        }
        val root = try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            return DecodeResult.Error("File is not a valid JSON backup.")
        }

        return try {
            if (root.has("format") && !root.isNull("format")) {
                val fmt = readString(root, "format", "")
                if (fmt != FORMAT) {
                    throw ValidationException("This file is not a Trending backup.")
                }
            }

            if (!root.has("version") || root.isNull("version")) {
                throw ValidationException("Backup file is missing its version number.")
            }
            val version = readInt(root, "version", -1)
            if (version > VERSION) {
                throw ValidationException("Backup version $version is newer than this app supports.")
            }
            if (version < 1) {
                throw ValidationException("Unsupported backup version $version.")
            }

            val exportedAtSec = readLong(root, "exportedAtSec", 0L).coerceAtLeast(0L)

            val settingsObj = readObject(root, "settings")
            val interests = readStringList(root, "interests")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(MAX_INTERESTS)
            val mutes = readStringList(root, "mutes")
                .mapNotNull(::normalizeMute)
                .distinct()
                .take(MAX_MUTED)
            val stack = readStringList(root, "stack")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
            val readMarks = readStringList(root, "readMarks")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_SEEN)
            val saved = readSavedList(root, "saved")

            val parsedSettings = parseSettings(
                obj = settingsObj,
                interests = interests,
                mutes = mutes,
                stack = stack,
                readMarks = readMarks,
            )

            DecodeResult.Ok(
                Payload(
                    version = version,
                    exportedAtSec = exportedAtSec,
                    settings = parsedSettings,
                    interests = interests,
                    mutes = mutes,
                    stack = stack,
                    saved = saved,
                    readMarks = readMarks,
                ),
            )
        } catch (e: ValidationException) {
            DecodeResult.Error(e.message ?: "Backup file is damaged.")
        } catch (_: Exception) {
            DecodeResult.Error("Backup file is damaged and could not be read.")
        }
    }

    /**
     * Apply a validated [payload] onto [currentSettings] and [currentSaved]:
     * - replaces settings (never setting onboarded to false)
     * - merges saved stories by story id (keeping newest savedAt)
     * - merges read marks by id
     */
    fun merge(
        currentSettings: Settings,
        currentSaved: List<Saved>,
        payload: Payload,
    ): MergedState {
        val mergedRead = mergeReadMarks(currentSettings.seen, payload.readMarks)
        val mergedSaved = mergeSaved(currentSaved, payload.saved)
        val mergedSettings = payload.settings.copy(
            interests = payload.interests,
            muted = payload.mutes,
            stackDependencies = payload.stack,
            seen = mergedRead,
            // Never restore onboarded as false.
            onboarded = true,
            lastBriefingSeenSec = maxOf(currentSettings.lastBriefingSeenSec, payload.settings.lastBriefingSeenSec),
            lastFeedVisitSec = maxOf(currentSettings.lastFeedVisitSec, payload.settings.lastFeedVisitSec),
        ).withAtLeastOneFeed()
        return MergedState(settings = mergedSettings, saved = mergedSaved)
    }

    /** Merge saved stories by [Story.id], keeping the newer [Saved.savedAt] on conflicts. */
    fun mergeSaved(
        current: List<Saved>,
        incoming: List<Saved>,
        max: Int = MAX_SAVED,
    ): List<Saved> {
        val byId = LinkedHashMap<String, Saved>(current.size + incoming.size)
        for (item in current) {
            val existing = byId[item.story.id]
            if (existing == null || item.savedAt > existing.savedAt) {
                byId[item.story.id] = item
            }
        }
        for (item in incoming) {
            val existing = byId[item.story.id]
            if (existing == null || item.savedAt >= existing.savedAt) {
                byId[item.story.id] = item
            }
        }
        return byId.values
            .sortedByDescending { it.savedAt }
            .take(max.coerceAtLeast(0))
    }

    /** Merge read marks by id, preserving order and capping at [max]. */
    fun mergeReadMarks(
        current: List<String>,
        incoming: List<String>,
        max: Int = MAX_SEEN,
    ): List<String> {
        val out = LinkedHashSet<String>(current.size + incoming.size)
        for (id in current) {
            val clean = id.trim()
            if (clean.isNotEmpty()) out.add(clean)
        }
        for (id in incoming) {
            val clean = id.trim()
            if (clean.isNotEmpty()) out.add(clean)
        }
        return out.take(max.coerceAtLeast(0))
    }

    private fun parseSettings(
        obj: JSONObject?,
        interests: List<String>,
        mutes: List<String>,
        stack: List<String>,
        readMarks: List<String>,
    ): Settings {
        val defaults = Settings()
        if (obj == null) {
            return defaults.copy(
                interests = interests,
                muted = mutes,
                stackDependencies = stack,
                seen = readMarks,
                onboarded = true,
            ).withAtLeastOneFeed()
        }
        val themeKey = readStringOrNull(obj, "themeMode")
        val chartStyleKey = readStringOrNull(obj, "chartStyle")
        val chartMethodKey = readStringOrNull(obj, "chartMethod")
        val sourceKey = readStringOrNull(obj, "source")
        val modeKey = readStringOrNull(obj, "mode")
        val ghSourceKey = readStringOrNull(obj, "ghSource")
        val ghSortKey = readStringOrNull(obj, "ghSort")
        // Validate boolean type if present, even though restore never lets onboarded become false.
        readBoolean(obj, "onboarded", true)
        // Validate legacy showSpikes type if present in older backups, then ignore.
        if (obj.has("showSpikes") && !obj.isNull("showSpikes")) {
            readBoolean(obj, "showSpikes", false)
        }

        val rawSource = if (sourceKey != null) Source.from(sourceKey) else defaults.source
        val rawMode = if (modeKey != null) Mode.from(modeKey) else defaults.mode
        val rawWorld = readBoolean(obj, "world", defaults.world)
        val rawSpikes = readBoolean(obj, "spikes", defaults.spikes)
        val rawTrendshift = readBoolean(obj, "trendshift", defaults.trendshift)
        val rawGhOfficial = readBoolean(obj, "ghOfficial", defaults.ghOfficial)
        val rawShowTrending = readBoolean(obj, "showTrending", defaults.showTrending)
        val rawShowTrendshift = readBoolean(obj, "showTrendshift", defaults.showTrendshift)
        val rawShowNew = readBoolean(obj, "showNew", defaults.showNew)

        // Older backups without ghSource pass through the same two-tab migration.
        val effectiveSchema = if (ghSourceKey != null) SettingsStore.SCHEMA else 4
        val migrated = SettingsStore.migrateToTwoTabs(
            storedSchema = effectiveSchema,
            world = rawWorld,
            spikes = rawSpikes,
            trendshift = rawTrendshift,
            source = rawSource,
            ghOfficial = rawGhOfficial,
            mode = rawMode,
            showTrending = rawShowTrending,
            showTrendshift = rawShowTrendshift,
            showNew = rawShowNew,
            storedGhSource = ghSourceKey,
        )

        return Settings(
            source = rawSource,
            mode = migrated.mode,
            hours = normalizeHours(readInt(obj, "hours", defaults.hours)),
            seen = readMarks,
            themeMode = if (themeKey != null) ThemeMode.from(themeKey) else defaults.themeMode,
            palette = readInt(obj, "palette", defaults.palette).coerceAtLeast(0),
            dynamicColor = readBoolean(obj, "dynamicColor", defaults.dynamicColor),
            hideSpam = readBoolean(obj, "hideSpam", defaults.hideSpam),
            chartStyle = if (chartStyleKey != null) ChartStyle.from(chartStyleKey) else defaults.chartStyle,
            chartMethod = if (chartMethodKey != null) ChartMethod.from(chartMethodKey) else defaults.chartMethod,
            openInApp = readBoolean(obj, "openInApp", defaults.openInApp),
            notify = readBoolean(obj, "notify", defaults.notify),
            notifyBreaking = readBoolean(obj, "notifyBreaking", defaults.notifyBreaking),
            notifySecurity = readBoolean(obj, "notifySecurity", defaults.notifySecurity),
            interests = interests,
            sensitivity = readInt(obj, "sensitivity", defaults.sensitivity).coerceIn(0, 2),
            intervalMin = readInt(obj, "intervalMin", defaults.intervalMin).coerceAtLeast(15),
            notifyHn = readBoolean(obj, "notifyHn", defaults.notifyHn),
            notifyGh = readBoolean(obj, "notifyGh", defaults.notifyGh),
            stackDependencies = stack,
            ghOfficial = rawGhOfficial,
            spikes = false,
            world = rawWorld,
            trendshift = false,
            tabs = readString(obj, "tabs", defaults.tabs),
            onboarded = true,
            showWorld = readBoolean(obj, "showWorld", defaults.showWorld),
            showHn = readBoolean(obj, "showHn", defaults.showHn),
            showTrending = migrated.showTrending,
            showTrendshift = migrated.showTrendshift,
            showNew = migrated.showNew,
            ghSource = migrated.ghSource,
            ghSort = if (ghSortKey != null) GitHubSort.from(ghSortKey) else defaults.ghSort,
            ghMinForks = normalizeMinForks(readInt(obj, "ghMinForks", defaults.ghMinForks)),
            compactCards = readBoolean(obj, "compactCards", defaults.compactCards),
            reduceMotion = readBoolean(obj, "reduceMotion", defaults.reduceMotion),
            swipeActions = readBoolean(obj, "swipeActions", defaults.swipeActions),
            showMovers = readBoolean(obj, "showMovers", defaults.showMovers),
            muted = mutes,
        ).withFeedId(migrated.feedId, mode = migrated.mode).withAtLeastOneFeed()
    }

    private fun readSavedList(root: JSONObject, key: String): List<Saved> {
        if (!root.has(key) || root.isNull(key)) return emptyList()
        val raw = root.get(key)
        if (raw !is JSONArray) {
            throw ValidationException("Field '$key' must be a list.")
        }
        val out = ArrayList<Saved>(raw.length())
        for (i in 0 until raw.length()) {
            val elem = raw.get(i)
            if (elem !is JSONObject) {
                throw ValidationException("Saved story #${i + 1} must be an object.")
            }
            val id = readString(elem, "id", "").trim()
            if (id.isEmpty()) {
                throw ValidationException("Saved story #${i + 1} is missing an id.")
            }
            out.add(
                Saved(
                    story = Story(
                        id = id,
                        title = readString(elem, "title", ""),
                        url = readString(elem, "url", ""),
                        talk = readString(elem, "talk", ""),
                        score = readDouble(elem, "score", 0.0),
                        extra = readDouble(elem, "extra", 0.0),
                        meta = readString(elem, "meta", ""),
                        blurb = readString(elem, "blurb", ""),
                        t = readLong(elem, "t", 0L),
                        flags = readInt(elem, "flags", 0),
                        tag = readString(elem, "tag", ""),
                        domain = readString(elem, "domain", ""),
                    ),
                    savedAt = readLong(elem, "savedAt", 0L),
                ),
            )
        }
        return out
    }

    private fun readObject(obj: JSONObject, key: String): JSONObject? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.get(key)
        if (v !is JSONObject) {
            throw ValidationException("Field '$key' must be an object.")
        }
        return v
    }

    private fun readStringList(obj: JSONObject, key: String): List<String> {
        if (!obj.has(key) || obj.isNull(key)) return emptyList()
        val v = obj.get(key)
        if (v !is JSONArray) {
            throw ValidationException("Field '$key' must be a list.")
        }
        return List(v.length()) { i ->
            val elem = v.get(i)
            if (elem !is String) {
                throw ValidationException("Every item in '$key' must be text.")
            }
            elem
        }
    }

    private fun readString(obj: JSONObject, key: String, default: String): String {
        if (!obj.has(key) || obj.isNull(key)) return default
        val v = obj.get(key)
        if (v !is String) {
            throw ValidationException("Field '$key' must be text.")
        }
        return v
    }

    private fun readStringOrNull(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.get(key)
        if (v !is String) {
            throw ValidationException("Field '$key' must be text.")
        }
        return v
    }

    private fun readBoolean(obj: JSONObject, key: String, default: Boolean): Boolean {
        if (!obj.has(key) || obj.isNull(key)) return default
        val v = obj.get(key)
        if (v !is Boolean) {
            throw ValidationException("Field '$key' must be true or false.")
        }
        return v
    }

    private fun readInt(obj: JSONObject, key: String, default: Int): Int {
        if (!obj.has(key) || obj.isNull(key)) return default
        val v = obj.get(key)
        return when {
            v is Int -> v
            v is Long && v in Int.MIN_VALUE..Int.MAX_VALUE -> v.toInt()
            else -> throw ValidationException("Field '$key' must be a whole number.")
        }
    }

    private fun readLong(obj: JSONObject, key: String, default: Long): Long {
        if (!obj.has(key) || obj.isNull(key)) return default
        val v = obj.get(key)
        return when (v) {
            is Int -> v.toLong()
            is Long -> v
            else -> throw ValidationException("Field '$key' must be a whole number.")
        }
    }

    private fun readDouble(obj: JSONObject, key: String, default: Double): Double {
        if (!obj.has(key) || obj.isNull(key)) return default
        val v = obj.get(key)
        if (v is Boolean || v !is Number) {
            throw ValidationException("Field '$key' must be a number.")
        }
        val d = v.toDouble()
        if (!d.isFinite()) {
            throw ValidationException("Field '$key' must be a valid number.")
        }
        return d
    }

    private fun plural(count: Int, one: String, many: String): String =
        if (count == 1) "1 $one" else "$count $many"

    private class ValidationException(message: String) : Exception(message)
}
