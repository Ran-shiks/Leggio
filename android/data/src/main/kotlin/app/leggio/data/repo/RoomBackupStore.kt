package app.leggio.data.repo

import android.content.ContentValues
import androidx.sqlite.db.SupportSQLiteDatabase
import app.leggio.core.port.BackupStore
import app.leggio.core.port.RestoreSession
import app.leggio.data.db.LeggioDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream

/**
 * `BackupStore` over Room and `filesDir` (the design notes "Backup format"): `database.json` with every
 * persistent table, `books/` and `covers/` files. `beginRestore().commit` swaps database rows and files in one step
 * (staging folder + one SQLite transaction + directory renames), so a failed restore changes nothing.
 */
class RoomBackupStore(
    private val database: LeggioDatabase,
    private val filesDir: File,
) : BackupStore {
    override fun exportDatabase(): String {
        val db = database.openHelper.readableDatabase
        val tables = JSONObject()
        for (table in TABLES) {
            val rows = JSONArray()
            db.query("SELECT * FROM `$table`").use { cursor ->
                while (cursor.moveToNext()) {
                    val row = JSONObject()
                    for (i in 0 until cursor.columnCount) {
                        val column = cursor.getColumnName(i)
                        val value: Any? =
                            when (cursor.getType(i)) {
                                android.database.Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                                android.database.Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
                                android.database.Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
                                else -> cursor.getString(i)
                            }
                        row.put(column, if (table == "book" && column in PATH_COLUMNS) relative(value) else value)
                    }
                    rows.put(row)
                }
            }
            tables.put(table, rows)
        }
        return JSONObject().put("schema", SCHEMA).put("tables", tables).toString()
    }

    override fun listFiles(): List<String> =
        DIRS.flatMap { dir ->
            File(filesDir, dir)
                .listFiles { f -> f.isFile && !f.name.endsWith(".tmp") }
                .orEmpty()
                .sortedBy { it.name }
                .map { "$dir/${it.name}" }
        }

    override fun openFile(relativePath: String): InputStream {
        require(isSafe(relativePath)) { "bad path $relativePath" }
        return File(filesDir, relativePath).inputStream()
    }

    override fun beginRestore(): RestoreSession = Session()

    private fun relative(value: Any?): Any? {
        val text = value as? String ?: return value
        val prefix = filesDir.path + "/"
        return if (text.startsWith(prefix)) text.removePrefix(prefix) else text
    }

    /** A restored path must be `books/<name>` or `covers/<name>`; anything else fails the whole restore. */
    private fun absolute(
        column: String,
        value: Any?,
    ): Any? {
        val text = value as? String ?: return value
        val expected = if (column == "file_path") "books" else "covers"
        require(isSafe(text) && text.startsWith("$expected/")) { "unsafe $column in backup" }
        return File(filesDir, text).path
    }

    init {
        // A process killed during a restore leaves these behind; they are never needed after a restart.
        File(filesDir, STAGING).deleteRecursively()
        File(filesDir, ASIDE).deleteRecursively()
    }

    private inner class Session : RestoreSession {
        private val staging = File(filesDir, STAGING).also { it.deleteRecursively() }

        override fun putFile(
            relativePath: String,
            content: InputStream,
        ) {
            require(isSafe(relativePath)) { "bad path $relativePath" }
            val target = File(staging, relativePath)
            target.parentFile?.mkdirs()
            target.outputStream().use { content.copyTo(it) }
        }

        override fun commit(databaseJson: String) {
            val tables = JSONObject(databaseJson).getJSONObject("tables")
            val db = database.openHelper.writableDatabase
            val aside = File(filesDir, ASIDE).also { it.deleteRecursively() }
            val moved = mutableListOf<String>()
            db.beginTransaction()
            try {
                replaceRows(db, tables)
                // Files last: any failure above leaves the live folders untouched; a failure here rolls the rows back.
                aside.mkdirs()
                for (dir in DIRS) {
                    val live = File(filesDir, dir)
                    if (live.exists()) check(live.renameTo(File(aside, dir))) { "cannot move $dir aside" }
                    moved += dir
                    val staged = File(staging, dir)
                    if (staged.exists()) check(staged.renameTo(live)) { "cannot move staged $dir" } else live.mkdirs()
                }
                db.setTransactionSuccessful()
            } catch (e: Throwable) {
                for (dir in moved) {
                    File(filesDir, dir).deleteRecursively()
                    File(aside, dir).takeIf { it.exists() }?.renameTo(File(filesDir, dir))
                }
                throw e
            } finally {
                db.endTransaction()
            }
            aside.deleteRecursively()
            staging.deleteRecursively()
        }

        override fun abort() {
            staging.deleteRecursively()
        }

        private fun replaceRows(
            db: SupportSQLiteDatabase,
            tables: JSONObject,
        ) {
            for (table in TABLES.reversed()) db.execSQL("DELETE FROM `$table`")
            db.execSQL("DELETE FROM `applied_op`")
            for (table in TABLES) {
                val rows = tables.optJSONArray(table) ?: continue
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val values = ContentValues()
                    for (column in row.keys()) {
                        val value = row.get(column).takeUnless { it == JSONObject.NULL }
                        val stored = if (table == "book" && column in PATH_COLUMNS) absolute(column, value) else value
                        when (stored) {
                            null -> values.putNull(column)
                            is Int -> values.put(column, stored)
                            is Long -> values.put(column, stored)
                            is Double -> values.put(column, stored)
                            is Boolean -> values.put(column, if (stored) 1 else 0)
                            else -> values.put(column, stored.toString())
                        }
                    }
                    check(db.insert(table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values) != -1L) {
                        "cannot insert into $table"
                    }
                }
            }
        }
    }

    /** `books/<name>` or `covers/<name>`, a plain file name: no `..`, no separators, not absolute. */
    private fun isSafe(path: String): Boolean {
        val dir = DIRS.firstOrNull { path.startsWith("$it/") } ?: return false
        val name = path.removePrefix("$dir/")
        return name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name && '\u0000' !in name
    }

    private companion object {
        const val SCHEMA = 1
        const val STAGING = "restore-staging"
        const val ASIDE = "restore-old"
        val DIRS = listOf("books", "covers")
        val PATH_COLUMNS = setOf("file_path", "cover_path")

        /** Parents before children: insertion order of a restore (deletion goes backwards). */
        val TABLES =
            listOf(
                "profile",
                "device",
                "book",
                "shelf",
                "book_shelf",
                "guest_shelf_access",
                "reading_state",
                "annotation",
                "color_label",
                "owner_overlay",
                "setting",
            )
    }
}
