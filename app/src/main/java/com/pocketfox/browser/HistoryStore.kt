package com.pocketfox.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.concurrent.Executors

/** Browsing history, kept in a private database on this phone. Incognito never writes here. */
object HistoryStore {
    class Entry(val id: Long, val url: String, val title: String, val visited: Long)

    private class Helper(c: Context) : SQLiteOpenHelper(c, "history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "url TEXT NOT NULL, title TEXT NOT NULL DEFAULT '', visited INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX idx_history_visited ON history(visited)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    private val io = Executors.newSingleThreadExecutor()
    private var helper: Helper? = null
    private const val MAX_ROWS = 5000

    private fun db(c: Context): SQLiteDatabase = synchronized(this) {
        (helper ?: Helper(c.applicationContext).also { helper = it }).writableDatabase
    }

    fun visit(c: Context, url: String) {
        io.execute {
            val d = db(c)
            val now = System.currentTimeMillis()
            d.rawQuery("SELECT id, url, visited FROM history ORDER BY id DESC LIMIT 1", null).use { cur ->
                if (cur.moveToFirst() && cur.getString(1) == url && now - cur.getLong(2) < 60_000) {
                    d.execSQL("UPDATE history SET visited = ? WHERE id = ?", arrayOf(now, cur.getLong(0)))
                    return@execute
                }
            }
            d.insert("history", null, ContentValues().apply {
                put("url", url)
                put("title", "")
                put("visited", now)
            })
            d.execSQL(
                "DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY id DESC LIMIT $MAX_ROWS)"
            )
        }
    }

    fun setTitle(c: Context, url: String, title: String) {
        io.execute {
            db(c).execSQL(
                "UPDATE history SET title = ? WHERE id = (SELECT MAX(id) FROM history WHERE url = ?)",
                arrayOf(title, url)
            )
        }
    }

    fun search(c: Context, query: String, limit: Int = 500): List<Entry> {
        val q = "%" + query.trim() + "%"
        val out = ArrayList<Entry>()
        db(c).rawQuery(
            "SELECT id, url, title, visited FROM history WHERE url LIKE ? OR title LIKE ? " +
                "ORDER BY visited DESC LIMIT $limit",
            arrayOf(q, q)
        ).use { cur ->
            while (cur.moveToNext()) {
                out.add(Entry(cur.getLong(0), cur.getString(1), cur.getString(2), cur.getLong(3)))
            }
        }
        return out
    }

    fun delete(c: Context, id: Long) {
        db(c).delete("history", "id = ?", arrayOf(id.toString()))
    }

    fun clear(c: Context) {
        db(c).delete("history", null, null)
    }
}
