package app.leggio.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import app.leggio.data.db.LeggioDatabase
import app.leggio.data.files.FilesDirBookFileStore
import app.leggio.data.repo.RoomBackupStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException

/** Regression tests for docs/REVIEW-V1.md: migration without data loss, restore path safety, file store containment. */
class ReviewFixesTest {
    @get:Rule
    val helper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LeggioDatabase::class.java)

    private lateinit var root: File

    @Before
    fun setUp() {
        root = File(context.cacheDir, "review-${System.nanoTime()}").also { it.mkdirs() }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    // ---- (1) migration ----

    @Test
    fun migration1to2KeepsExistingRowsAndAddsAppliedOp() {
        val name = "migration-${System.nanoTime()}"
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO profile(id,name,role,can_download,can_upload,created_at) VALUES('owner','Admin','OWNER',1,1,5)")
            execSQL(
                "INSERT INTO book(id,sha256,format,title,author,cover_path,file_path,size_bytes,has_text,source," +
                    "added_by_profile_id,added_at)" +
                    " VALUES('b1','sha','EPUB','Dracula','Stoker',NULL,'/x/books/b1.epub',10,NULL,'IMPORT','owner',7)",
            )
            execSQL("INSERT INTO setting(`key`,`value`) VALUES('k','v')")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 2, true, DataModule.MIGRATION_1_2)
        db.query("SELECT title FROM book WHERE id='b1'").use {
            assertTrue(it.moveToFirst())
            assertEquals("Dracula", it.getString(0))
        }
        db.query("SELECT name FROM profile WHERE id='owner'").use {
            assertTrue(it.moveToFirst())
            assertEquals("Admin", it.getString(0))
        }
        db.query("SELECT value FROM setting WHERE `key`='k'").use { assertTrue(it.moveToFirst()) }
        db.execSQL("INSERT INTO applied_op(op_id, applied_at) VALUES('op',1)")
        db.query("SELECT COUNT(*) FROM applied_op").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        db.close()
    }

    @Test
    fun openingADatabaseOfANewerVersionFailsLoudlyAndKeepsTheData() {
        val name = "newer-${System.nanoTime()}"
        val first = DataModule(context, name)
        first.database.openHelper.writableDatabase.execSQL(
            "INSERT INTO profile(id,name,role,can_download,can_upload,created_at) VALUES('owner','Admin','OWNER',1,1,5)",
        )
        first.database.openHelper.writableDatabase
            .execSQL("PRAGMA user_version = 99")
        first.database.close()
        try {
            val second = DataModule(context, name)
            assertThrows(IllegalStateException::class.java) { second.database.openHelper.writableDatabase }
            second.database.close()
            // The file was not wiped: the row is still there when read with plain SQLite.
            val raw =
                android.database.sqlite.SQLiteDatabase
                    .openDatabase(context.getDatabasePath(name).path, null, 0)
            raw.use {
                it.rawQuery("SELECT name FROM profile WHERE id='owner'", null).use { c ->
                    assertTrue("data was wiped", c.moveToFirst())
                    assertEquals("Admin", c.getString(0))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    // ---- (3) restore safety ----

    private fun databaseJson(
        bookFilePath: String,
        bookCoverPath: String? = null,
    ): String {
        val profile =
            JSONObject()
                .put("id", "new")
                .put("name", "Restored")
                .put("role", "OWNER")
                .put("can_download", 1)
                .put("can_upload", 1)
                .put("created_at", 1)
        val book =
            JSONObject()
                .put("id", "b9")
                .put("sha256", "s9")
                .put("format", "EPUB")
                .put("title", "T")
                .put("author", "A")
                .put("cover_path", bookCoverPath ?: JSONObject.NULL)
                .put("file_path", bookFilePath)
                .put("size_bytes", 1)
                .put("has_text", JSONObject.NULL)
                .put("source", "IMPORT")
                .put("added_by_profile_id", "new")
                .put("added_at", 1)
        return JSONObject()
            .put("schema", 1)
            .put("tables", JSONObject().put("profile", JSONArray().put(profile)).put("book", JSONArray().put(book)))
            .toString()
    }

    private fun profileIds(m: DataModule): List<String> =
        m.database.openHelper.readableDatabase.query("SELECT id FROM profile ORDER BY id").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    private fun withStore(block: (DataModule, RoomBackupStore) -> Unit) {
        val m = DataModule(context, databaseName = null)
        try {
            m.profiles.insert(profile("live", ownerRole))
            block(m, RoomBackupStore(m.database, root))
        } finally {
            m.database.close()
        }
    }

    private val ownerRole = app.leggio.core.model.Role.OWNER

    @Test
    fun restoreRefusesUnsafeBookPathsAndChangesNothing() {
        val bad =
            listOf(
                "../x" to null,
                "/data/data/app.leggio/databases/leggio.db" to null,
                "books/../x" to null,
                "books/a/b.epub" to null,
                "other/x.epub" to null,
                "covers/x.jpg" to null,
                "books/ok.epub" to "../x.jpg",
                "books/ok.epub" to "/abs/x.jpg",
                "books/ok.epub" to "books/x.jpg",
            )
        for ((file, cover) in bad) {
            withStore { m, store ->
                File(root, "books").mkdirs()
                File(root, "books/live.epub").writeText("live")
                val session = store.beginRestore()
                assertThrows("$file / $cover", IllegalArgumentException::class.java) { session.commit(databaseJson(file, cover)) }
                session.abort()
                assertEquals("rows must be rolled back for $file / $cover", listOf("live"), profileIds(m))
                assertEquals("live", File(root, "books/live.epub").readText())
            }
            File(root, "books").deleteRecursively()
        }
    }

    @Test
    fun restoreAcceptsSafePathsAndRewritesThemUnderFilesDir() {
        withStore { m, store ->
            val session = store.beginRestore()
            session.putFile("books/ok.epub", "data".byteInputStream())
            session.putFile("covers/ok.jpg", "img".byteInputStream())
            session.commit(databaseJson("books/ok.epub", "covers/ok.jpg"))
            assertEquals(listOf("new"), profileIds(m))
            assertEquals("data", File(root, "books/ok.epub").readText())
            val book = m.books.get("b9")!!
            assertEquals(File(root, "books/ok.epub").path, book.filePath)
            assertEquals(File(root, "covers/ok.jpg").path, book.coverPath)
        }
    }

    @Test
    fun restoreRefusesTraversalFileNames() {
        withStore { _, store ->
            val session = store.beginRestore()
            for (bad in listOf("../x", "books/../x", "/etc/x", "books/a/b", "books\\x", "other/x", "books/")) {
                assertThrows(bad, IllegalArgumentException::class.java) { session.putFile(bad, "x".byteInputStream()) }
            }
            assertThrows(IllegalArgumentException::class.java) { store.openFile("../x") }
            session.abort()
            assertFalse(File(root, "x").exists())
        }
    }

    @Test
    fun staleRestoreFoldersAreRemovedAtStart() {
        File(root, "restore-old/books").mkdirs()
        File(root, "restore-old/books/a.epub").writeText("a")
        File(root, "restore-staging/covers").mkdirs()
        File(root, "restore-staging/covers/a.jpg").writeText("a")
        withStore { _, _ ->
            assertFalse(File(root, "restore-old").exists())
            assertFalse(File(root, "restore-staging").exists())
        }
    }

    // ---- (3) file store containment ----

    @Test
    fun fileStoreRefusesPathsOutsideBooksAndCovers() {
        val store = FilesDirBookFileStore(root)
        val outside = File(context.cacheDir, "secret-${System.nanoTime()}").also { it.writeText("secret") }
        File(root, "leggio.db").writeText("db")
        try {
            val attempts =
                listOf(
                    outside.path,
                    "../${outside.name}",
                    "books/../../${outside.name}",
                    "${root.path}/books/../../${outside.name}",
                    "leggio.db",
                    "${root.path}/leggio.db",
                )
            for (path in attempts) {
                assertFalse("exists($path)", store.exists(path))
                assertThrows(path, FileNotFoundException::class.java) { store.open(path) }
                store.delete(path)
            }
            assertTrue("delete must not remove files outside the data folder", outside.exists())
            assertTrue(File(root, "leggio.db").exists())
        } finally {
            outside.delete()
        }
    }

    @Test
    fun fileStoreStillServesAndDeletesItsOwnFiles() {
        val store = FilesDirBookFileStore(root)
        val path = store.saveBook("id", "epub", "abc".byteInputStream())
        assertTrue(store.exists(path))
        assertEquals("abc", store.open(path).use { String(it.readBytes()) })
        assertTrue(store.exists("books/id.epub"))
        store.delete(path)
        assertFalse(store.exists(path))
    }
}
