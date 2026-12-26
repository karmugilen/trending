package app.karmugil.trending.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device score history for Rising velocity and growth charts.
 * Rows are `(id, t, score, extra)`; older than [KEEP_DAYS] are pruned.
 * Local only — nothing leaves the device.
 */
class SnapshotStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
                id TEXT NOT NULL,
                t INTEGER NOT NULL,
                score REAL NOT NULL,
                extra REAL NOT NULL DEFAULT 0,
                PRIMARY KEY (id, t)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_snapshots_t ON $TABLE(t)")
        // PRIMARY KEY (id, t) already covers batched id lookups; keep t index for prune.
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_snapshots_t ON $TABLE(t)")
        }
    }

    /**
     * Insert or replace samples. Coalesces a point that lands within [COALESCE_SECS]
     * of the previous sample for the same id (updates that row instead).
     */
    fun upsert(samples: List<Sample>, nowSec: Long = System.currentTimeMillis() / 1000) {
        if (samples.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (s in samples) {
                if (s.id.isBlank() || s.t <= 0L) continue
                val last = latestFor(db, s.id)
                if (last != null && s.t - last.t < COALESCE_SECS) {
                    db.delete(TABLE, "id = ? AND t = ?", arrayOf(s.id, last.t.toString()))
                    insert(db, s.copy(t = s.t.coerceAtLeast(last.t)))
                } else {
                    insert(db, s)
                }
            }
            prune(db, nowSec)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Replace history for many ids from Rust's export JSON map. */
    fun replaceFromHistoryJson(json: String, nowSec: Long = System.currentTimeMillis() / 1000) {
        if (json.isBlank() || json == "{}") return
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            Log.w(TAG, "bad history json", e)
            return
        }
        val batch = ArrayList<Sample>(256)
        val keys = root.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val arr = root.optJSONArray(id) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optLong("t", 0L)
                if (t <= 0L) continue
                batch.add(
                    Sample(
                        id = id,
                        t = t,
                        score = o.optDouble("score", 0.0),
                        extra = o.optDouble("extra", 0.0),
                    ),
                )
            }
        }
        if (batch.isEmpty()) return
        // Keep the newest samples per id so JNI export/import stays bounded.
        val capped = LinkedHashMap<String, ArrayList<Sample>>()
        for (s in batch) {
            val list = capped.getOrPut(s.id) { ArrayList() }
            list.add(s)
        }
        val trimmed = ArrayList<Sample>(batch.size.coerceAtMost(capped.size * MAX_SAMPLES_PER_ID))
        for ((_, list) in capped) {
            if (list.size > MAX_SAMPLES_PER_ID) {
                list.sortBy { it.t }
                trimmed.addAll(list.subList(list.size - MAX_SAMPLES_PER_ID, list.size))
            } else {
                trimmed.addAll(list)
            }
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Full sync from core: drop then insert so deletions/prunes stick.
            db.delete(TABLE, null, null)
            for (s in trimmed) {
                insert(db, s)
            }
            prune(db, nowSec)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * JSON map `{ id: [{t,score,extra}, ...] }` for [TrendingCore.importHistory].
     * Returns "{}" only when the table is empty. Database errors propagate —
     * callers must not treat a failure as an empty history.
     */
    fun exportHistoryJson(): String {
        val db = readableDatabase
        val byId = LinkedHashMap<String, JSONArray>()
        try {
            db.rawQuery(
                "SELECT id, t, score, extra FROM $TABLE ORDER BY id ASC, t ASC",
                null,
            ).use { c ->
                val iId = c.getColumnIndexOrThrow("id")
                val iT = c.getColumnIndexOrThrow("t")
                val iScore = c.getColumnIndexOrThrow("score")
                val iExtra = c.getColumnIndexOrThrow("extra")
                while (c.moveToNext()) {
                    val id = c.getString(iId)
                    val arr = byId.getOrPut(id) { JSONArray() }
                    arr.put(
                        JSONObject()
                            .put("t", c.getLong(iT))
                            .put("score", c.getDouble(iScore))
                            .put("extra", c.getDouble(iExtra)),
                    )
                }
            }
        } catch (e: Exception) {
            // Never convert a DB failure into "{}" — that would look like a
            // successful empty restore and let saveHistory wipe real rows.
            throw e
        }
        if (byId.isEmpty()) return "{}"
        val root = JSONObject()
        for ((id, arr) in byId) {
            root.put(id, arr)
        }
        return root.toString()
    }

    fun prune(nowSec: Long = System.currentTimeMillis() / 1000) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            prune(db, nowSec)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun count(): Long {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE", null).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    /** Samples for [id] with t >= [sinceSec], oldest first. */
    fun samplesFor(id: String, sinceSec: Long = 0L): List<Sample> {
        val out = ArrayList<Sample>()
        readableDatabase.rawQuery(
            "SELECT id, t, score, extra FROM $TABLE WHERE id = ? AND t >= ? ORDER BY t ASC",
            arrayOf(id, sinceSec.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Sample(
                        id = c.getString(0),
                        t = c.getLong(1),
                        score = c.getDouble(2),
                        extra = c.getDouble(3),
                    ),
                )
            }
        }
        return out
    }

    /**
     * Samples for many ids with t >= [sinceSec], grouped by id, each list oldest first.
     * Queries in chunks: Android SQLite rejects a single statement with more than 999 bound args,
     * which used to throw while a long feed was on screen.
     */
    fun samplesForIds(ids: Collection<String>, sinceSec: Long = 0L): Map<String, List<Sample>> {
        if (ids.isEmpty()) return emptyMap()
        val distinct = ids.distinct()
        val byId = LinkedHashMap<String, MutableList<Sample>>()
        val chunk = 400
        var start = 0
        while (start < distinct.size) {
            val end = minOf(start + chunk, distinct.size)
            queryIdChunk(distinct.subList(start, end), sinceSec, byId)
            start = end
        }
        return byId
    }

    private fun queryIdChunk(
        ids: List<String>,
        sinceSec: Long,
        into: MutableMap<String, MutableList<Sample>>,
    ) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(",") { "?" }
        val args = Array(ids.size + 1) { i ->
            if (i < ids.size) ids[i] else sinceSec.toString()
        }
        readableDatabase.rawQuery(
            "SELECT id, t, score, extra FROM $TABLE WHERE id IN ($placeholders) AND t >= ? ORDER BY id ASC, t ASC",
            args,
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val list = into.getOrPut(id) { ArrayList() }
                list.add(
                    Sample(
                        id = id,
                        t = c.getLong(1),
                        score = c.getDouble(2),
                        extra = c.getDouble(3),
                    ),
                )
            }
        }
    }

    private fun insert(db: SQLiteDatabase, s: Sample) {
        val values = ContentValues().apply {
            put("id", s.id)
            put("t", s.t)
            put("score", s.score)
            put("extra", s.extra)
        }
        db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun latestFor(db: SQLiteDatabase, id: String): Sample? {
        db.rawQuery(
            "SELECT id, t, score, extra FROM $TABLE WHERE id = ? ORDER BY t DESC LIMIT 1",
            arrayOf(id),
        ).use { c ->
            if (!c.moveToFirst()) return null
            return Sample(
                id = c.getString(0),
                t = c.getLong(1),
                score = c.getDouble(2),
                extra = c.getDouble(3),
            )
        }
    }

    private fun prune(db: SQLiteDatabase, nowSec: Long) {
        val cutoff = nowSec - KEEP_DAYS * 86_400L
        db.delete(TABLE, "t < ?", arrayOf(cutoff.toString()))
    }

    data class Sample(
        val id: String,
        val t: Long,
        val score: Double,
        val extra: Double = 0.0,
    )

    companion object {
        private const val TAG = "SnapshotStore"
        private const val DB_NAME = "score_snapshots.db"
        private const val DB_VERSION = 2
        private const val TABLE = "snapshots"
        /** Keep about two weeks of samples (IDEA Phase 1). */
        const val KEEP_DAYS = 14
        /** Cap chart history per story so export/import JSON stays small. */
        const val MAX_SAMPLES_PER_ID = 96
        /** Match Rust [store::record_history] coalesce window. */
        private const val COALESCE_SECS = 180L

        @Volatile private var instance: SnapshotStore? = null

        fun get(context: Context): SnapshotStore =
            instance ?: synchronized(this) {
                instance ?: SnapshotStore(context).also { instance = it }
            }
    }
}
