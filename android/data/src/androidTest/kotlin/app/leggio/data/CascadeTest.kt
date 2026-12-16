package app.leggio.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class CascadeTest {
    private lateinit var m: DataModule
    private val sql: SupportSQLiteDatabase get() = m.database.openHelper.writableDatabase

    @Before
    fun setUp() {
        m = DataModule(context, databaseName = null)
        m.profiles.insert(profile("owner", createdAt = 1))
        m.profiles.insert(profile("guest", createdAt = 2))
        m.devices.insert(device("d1", "owner"))
        m.devices.insert(device("d2", "guest"))
        listOf("b1", "b2").forEach { m.books.insert(book(it, profileId = "owner")) }
        listOf("s1", "s2").forEach { m.shelves.insert(shelf(it)) }
        m.shelves.setBookShelves("b1", listOf("s1", "s2"))
        m.shelves.setBookShelves("b2", listOf("s1"))
        for (p in listOf("owner", "guest")) for (b in listOf("b1", "b2")) m.readingStates.upsert(state(p, b))
        for (p in listOf("owner", "guest")) for (b in listOf("b1", "b2")) annotation("$p-$b", b, p)
        for (b in listOf("b1", "b2")) sql.execSQL("INSERT INTO owner_overlay(book_id, guest_profile_id) VALUES('$b','guest')")
        sql.execSQL("INSERT INTO guest_shelf_access(profile_id, shelf_id) VALUES('guest','s1')")
        sql.execSQL("INSERT INTO guest_shelf_access(profile_id, shelf_id) VALUES('guest','s2')")
        m.colorLabels.put("guest", 1, "Mine")
    }

    @After
    fun tearDown() = m.database.close()

    private fun annotation(
        id: String,
        bookId: String,
        profileId: String,
    ) = sql.execSQL(
        "INSERT INTO annotation(id, book_id, profile_id, kind, color, locator_json, quote, note, created_at, updated_at," +
            " deleted_at, updated_by_device_id) VALUES('$id','$bookId','$profileId','highlight',1,'{}','q','n',1,1,NULL,'d1')",
    )

    private fun count(
        table: String,
        where: String = "1=1",
    ): Int =
        sql.query("SELECT COUNT(*) FROM $table WHERE $where").use {
            it.moveToFirst()
            it.getInt(0)
        }

    @Test
    fun foreignKeysArePragmaEnabled() {
        sql.query("PRAGMA foreign_keys").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
    }

    @Test
    fun deletingBookRemovesAllItsDependents() {
        m.books.delete("b1")
        assertEquals(0, count("book_shelf", "book_id='b1'"))
        assertEquals(0, count("reading_state", "book_id='b1'"))
        assertEquals(0, count("annotation", "book_id='b1'"))
        assertEquals(0, count("owner_overlay", "book_id='b1'"))
        assertEquals(1, count("book_shelf", "book_id='b2'"))
        assertEquals(2, count("reading_state", "book_id='b2'"))
        assertEquals(2, count("annotation", "book_id='b2'"))
        assertEquals(1, count("owner_overlay", "book_id='b2'"))
        assertEquals(2, m.shelves.list().size)
        assertEquals(2, count("guest_shelf_access"))
    }

    @Test
    fun deletingShelfRemovesLinksAndGuestAccessButNotBooks() {
        m.shelves.delete("s1")
        assertEquals(0, count("book_shelf", "shelf_id='s1'"))
        assertEquals(0, count("guest_shelf_access", "shelf_id='s1'"))
        assertEquals(1, count("book_shelf", "shelf_id='s2'"))
        assertEquals(1, count("guest_shelf_access", "shelf_id='s2'"))
        assertEquals(2, m.books.list().size)
        assertEquals(4, count("reading_state"))
    }

    @Test
    fun deletingProfileRemovesItsDependents() {
        sql.execSQL("DELETE FROM profile WHERE id='guest'")
        assertEquals(0, count("device", "profile_id='guest'"))
        assertEquals(0, count("reading_state", "profile_id='guest'"))
        assertEquals(0, count("annotation", "profile_id='guest'"))
        assertEquals(0, count("owner_overlay", "guest_profile_id='guest'"))
        assertEquals(0, count("guest_shelf_access", "profile_id='guest'"))
        assertEquals(0, count("color_label", "profile_id='guest'"))
        assertEquals(2, count("reading_state", "profile_id='owner'"))
        assertEquals(2, count("annotation", "profile_id='owner'"))
        assertEquals(1, count("device", "profile_id='owner'"))
        assertEquals(2, m.books.list().size)
        assertEquals(3, count("book_shelf"))
    }
}
