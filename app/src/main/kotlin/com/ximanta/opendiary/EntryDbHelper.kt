package com.ximanta.opendiary

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Entry model.
 *
 * [completed] is only meaningful for task-like categories
 * ("Schedule/Tasks" and "Plan for Tomorrow"). It defaults to false everywhere
 * so existing call sites keep working.
 */
data class Entry(
    val id: Long,
    val category: String,
    val text: String,
    val timestamp: Long,
    val synced: Boolean = false,
    var completed: Boolean = false,
    val mood: String = "Calm",
    /** Bumped on every edit so an in-flight sync cannot mark newer text as synced. */
    val rev: Int = 0
)

/** A GitHub copy that still has to be removed. */
data class PendingDelete(val id: Long, val category: String, val timestamp: Long)

class EntryDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "daymark.db"
        const val DB_VERSION = 4

        const val TBL = "entries"
        const val COL_ID = "_id"
        const val COL_CATEGORY = "category"
        const val COL_TEXT = "text"
        const val COL_TIMESTAMP = "timestamp"
        const val COL_SYNCED = "synced"
        const val COL_COMPLETED = "completed"
        const val COL_MOOD = "mood"
        const val COL_REV = "rev"
        private const val TBL_DEL = "pending_deletes"
        private const val CREATE_DEL = "CREATE TABLE IF NOT EXISTS pending_deletes (" +
            "_id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, timestamp INTEGER NOT NULL)"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE " + TBL + " (" +
                COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COL_CATEGORY + " TEXT NOT NULL, " +
                COL_TEXT + " TEXT NOT NULL, " +
                COL_TIMESTAMP + " INTEGER NOT NULL, " +
                COL_SYNCED + " INTEGER NOT NULL DEFAULT 0, " +
                COL_COMPLETED + " INTEGER NOT NULL DEFAULT 0, " +
                COL_MOOD + " TEXT NOT NULL DEFAULT 'Calm', " +
                COL_REV + " INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(CREATE_DEL)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_timestamp ON $TBL ($COL_TIMESTAMP DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_category ON $TBL ($COL_CATEGORY)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_synced ON $TBL ($COL_SYNCED)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Never drop journal data during an app update.
        if (oldVersion < 2) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_timestamp ON $TBL ($COL_TIMESTAMP DESC)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_category ON $TBL ($COL_CATEGORY)")
        }
        if (oldVersion < 3) {
            // Add the completed flag for interactive tasks. Existing rows default to 0.
            db.execSQL("ALTER TABLE $TBL ADD COLUMN $COL_COMPLETED INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_synced ON $TBL ($COL_SYNCED)")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE $TBL ADD COLUMN $COL_MOOD TEXT NOT NULL DEFAULT 'Calm'")
            db.execSQL("ALTER TABLE $TBL ADD COLUMN $COL_REV INTEGER NOT NULL DEFAULT 0")
            db.execSQL(CREATE_DEL)
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Internal helpers
    // ─────────────────────────────────────────────────────────────────────

    /** Column list shared by every SELECT so indices stay in sync. */
    private val allColumns = arrayOf(
        COL_ID, COL_CATEGORY, COL_TEXT, COL_TIMESTAMP, COL_SYNCED, COL_COMPLETED, COL_MOOD, COL_REV
    )

    private fun cursorToEntry(c: Cursor): Entry = Entry(
        id = c.getLong(0),
        category = c.getString(1),
        text = c.getString(2),
        timestamp = c.getLong(3),
        synced = c.getInt(4) != 0,
        completed = c.getInt(5) != 0,
        mood = c.getString(6),
        rev = c.getInt(7)
    )

    // ─────────────────────────────────────────────────────────────────────
    // Writes
    // ─────────────────────────────────────────────────────────────────────

    fun insertEntry(category: String, text: String, timestamp: Long, mood: String = "Calm"): Long {
        val cv = ContentValues()
        cv.put(COL_CATEGORY, category)
        cv.put(COL_TEXT, text)
        cv.put(COL_TIMESTAMP, timestamp)
        cv.put(COL_SYNCED, 0)
        cv.put(COL_COMPLETED, 0)
        cv.put(COL_MOOD, mood)
        return writableDatabase.insert(TBL, null, cv)
    }

    /**
     * Marks the exact revision that was uploaded. If the entry was edited or deleted
     * while the upload was in flight, the uploaded copy is stale: queue its removal.
     */
    fun markSynced(sent: Entry) {
        val cv = ContentValues()
        cv.put(COL_SYNCED, 1)
        val updated = writableDatabase.update(
            TBL, cv, "$COL_ID = ? AND $COL_REV = ?", arrayOf(sent.id.toString(), sent.rev.toString())
        )
        if (updated == 0) queueRemoteDelete(sent.category, sent.timestamp)
    }

    /** Saves an edit. A copy already on GitHub is queued for replacement. */
    fun updateEntry(old: Entry, category: String, text: String, mood: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Re-read: a background sync may have changed the synced flag.
            val current = getEntry(old.id) ?: return
            if (current.synced) queueRemoteDelete(current.category, current.timestamp)
            val cv = ContentValues()
            cv.put(COL_CATEGORY, category)
            cv.put(COL_TEXT, text)
            cv.put(COL_MOOD, mood)
            cv.put(COL_SYNCED, 0)
            cv.put(COL_REV, current.rev + 1)
            db.update(TBL, cv, "$COL_ID = ?", arrayOf(old.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteEntry(id: Long): Boolean =
        writableDatabase.delete(TBL, "$COL_ID = ?", arrayOf(id.toString())) > 0

    fun queueRemoteDelete(category: String, timestamp: Long) {
        val cv = ContentValues()
        cv.put(COL_CATEGORY, category)
        cv.put(COL_TIMESTAMP, timestamp)
        writableDatabase.insert(TBL_DEL, null, cv)
    }

    fun getPendingDeletes(): List<PendingDelete> {
        val list = ArrayList<PendingDelete>()
        readableDatabase.query(TBL_DEL, arrayOf("_id", "category", "timestamp"), null, null, null, null, "_id ASC").use { c ->
            while (c.moveToNext()) list.add(PendingDelete(c.getLong(0), c.getString(1), c.getLong(2)))
        }
        return list
    }

    fun clearPendingDelete(id: Long) {
        writableDatabase.delete(TBL_DEL, "_id = ?", arrayOf(id.toString()))
    }

    fun getEntry(id: Long): Entry? =
        readableDatabase.query(TBL, allColumns, "$COL_ID = ?", arrayOf(id.toString()), null, null, null).use { c ->
            if (c.moveToFirst()) cursorToEntry(c) else null
        }

    // ─────────────────────────────────────────────────────────────────────
    // Reads
    // ─────────────────────────────────────────────────────────────────────

    fun getUnsynced(): ArrayList<Entry> {
        val list = ArrayList<Entry>()
        readableDatabase.query(
            TBL, allColumns,
            "$COL_SYNCED = 0", null, null, null,
            "$COL_TIMESTAMP ASC"
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToEntry(c))
        }
        return list
    }

    fun getAllEntries(): ArrayList<Entry> {
        val list = ArrayList<Entry>()
        readableDatabase.query(
            TBL, allColumns,
            null, null, null, null,
            "$COL_TIMESTAMP DESC"
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToEntry(c))
        }
        return list
    }

    fun hasEntrySince(timestamp: Long): Boolean =
        readableDatabase.rawQuery(
            "SELECT 1 FROM $TBL WHERE $COL_TIMESTAMP >= ? LIMIT 1", arrayOf(timestamp.toString())
        ).use { it.moveToFirst() }

    fun getUnsyncedCount(): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM $TBL WHERE $COL_SYNCED = 0", null
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }
}
