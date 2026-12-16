package app.leggio.data

import android.database.sqlite.SQLiteConstraintException
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Role
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class RepositoriesTest {
    private lateinit var m: DataModule

    @Before
    fun setUp() {
        m = DataModule(context, databaseName = null)
        m.profiles.insert(profile("p1"))
        m.profiles.insert(profile("p2", createdAt = 20))
        m.devices.insert(device("d1", "p1"))
    }

    @After
    fun tearDown() = m.database.close()

    @Test
    fun bookRoundTripsEveryField() {
        val b = book("b1")
        m.books.insert(b)
        assertEquals(b, m.books.get("b1"))
        assertEquals(b, m.books.findBySha256("sha-b1"))
        assertNull(m.books.get("nope"))
        assertNull(m.books.findBySha256("nope"))
    }

    @Test
    fun bookNullableFieldsAndEnumsRoundTrip() {
        val b =
            book("b2").copy(
                coverPath = null,
                hasText = null,
                format = BookFormat.EPUB,
                source = BookSource.UPLOAD,
            )
        m.books.insert(b)
        assertEquals(b, m.books.get("b2"))
        for (s in BookSource.entries) {
            m.books.insert(book("s-$s", addedAt = 1).copy(source = s))
            assertEquals(s, m.books.get("s-$s")!!.source)
        }
        m.books.insert(book("t").copy(hasText = true))
        assertEquals(true, m.books.get("t")!!.hasText)
    }

    @Test
    fun bookUpdateAndListOrderedByAddedAt() {
        m.books.insert(book("b2", addedAt = 3000))
        m.books.insert(book("b1", addedAt = 1000))
        m.books.insert(book("b3", addedAt = 2000))
        assertEquals(listOf("b1", "b3", "b2"), m.books.list().map { it.id })
        val updated = book("b3", addedAt = 2000).copy(title = "New", author = "Other", hasText = true, coverPath = null)
        m.books.update(updated)
        assertEquals(updated, m.books.get("b3"))
        m.books.delete("b3")
        assertNull(m.books.get("b3"))
    }

    @Test
    fun shelvesRoundTripAndAreOrdered() {
        m.shelves.insert(shelf("s1", "B", sortOrder = 2, createdAt = 1))
        m.shelves.insert(shelf("s2", "A", sortOrder = 1, createdAt = 5))
        m.shelves.insert(shelf("s3", "C", sortOrder = 1, createdAt = 2))
        assertEquals(listOf("s3", "s2", "s1"), m.shelves.list().map { it.id })
        val renamed = shelf("s1", "Renamed", sortOrder = 0, createdAt = 1)
        m.shelves.update(renamed)
        assertEquals(renamed, m.shelves.list().first())
        m.shelves.delete("s1")
        assertEquals(listOf("s3", "s2"), m.shelves.list().map { it.id })
    }

    @Test
    fun bookShelfLinksBothDirections() {
        listOf("b1", "b2").forEach { m.books.insert(book(it)) }
        listOf("s1", "s2", "s3").forEach { m.shelves.insert(shelf(it)) }
        m.shelves.setBookShelves("b1", listOf("s1", "s2"))
        m.shelves.setBookShelves("b2", listOf("s2"))
        assertEquals(setOf("s1", "s2"), m.shelves.shelfIds("b1").toSet())
        assertEquals(setOf("b1", "b2"), m.shelves.bookIds("s2").toSet())
        assertEquals(setOf("b1"), m.shelves.bookIds("s1").toSet())
        assertEquals(emptyList<String>(), m.shelves.bookIds("s3"))
    }

    @Test
    fun setBookShelvesReplacesAndDeduplicates() {
        m.books.insert(book("b1"))
        listOf("s1", "s2", "s3").forEach { m.shelves.insert(shelf(it)) }
        m.shelves.setBookShelves("b1", listOf("s1", "s2"))
        m.shelves.setBookShelves("b1", listOf("s3", "s3"))
        assertEquals(listOf("s3"), m.shelves.shelfIds("b1"))
        m.shelves.setBookShelves("b1", emptyList())
        assertEquals(emptyList<String>(), m.shelves.shelfIds("b1"))
    }

    @Test
    fun setBookShelvesIsAtomicWhenALinkIsInvalid() {
        m.books.insert(book("b1"))
        listOf("s1", "s2").forEach { m.shelves.insert(shelf(it)) }
        m.shelves.setBookShelves("b1", listOf("s1", "s2"))
        assertThrows(SQLiteConstraintException::class.java) {
            m.shelves.setBookShelves("b1", listOf("s1", "missing-shelf"))
        }
        assertEquals(setOf("s1", "s2"), m.shelves.shelfIds("b1").toSet())
    }

    @Test
    fun readingStateRoundTripUpsertAndReplace() {
        m.books.insert(book("b1"))
        m.books.insert(book("b2"))
        val s = state()
        m.readingStates.upsert(s)
        assertEquals(s, m.readingStates.get("p1", "b1"))
        assertNull(m.readingStates.get("p2", "b1"))
        val replaced = s.copy(progression = 1.0, status = ReadingStatus.FINISHED, locatorJson = null, lastOpenedAt = null)
        m.readingStates.upsert(replaced)
        assertEquals(replaced, m.readingStates.get("p1", "b1"))
        m.readingStates.upsert(state("p1", "b2", status = ReadingStatus.TO_READ))
        m.readingStates.upsert(state("p2", "b1"))
        assertEquals(
            setOf("b1", "b2"),
            m.readingStates
                .listForProfile("p1")
                .map { it.bookId }
                .toSet(),
        )
        assertEquals(1, m.readingStates.listForProfile("p2").size)
        for (st in ReadingStatus.entries) {
            m.readingStates.upsert(state("p2", "b2", status = st))
            assertEquals(st, m.readingStates.get("p2", "b2")!!.status)
        }
    }

    @Test
    fun profileAndDeviceRoundTrip() {
        val owner = profile("o", Role.OWNER, 1).copy(canDownload = false, canUpload = true)
        m.profiles.insert(owner)
        assertEquals(owner, m.profiles.get("o"))
        assertEquals(listOf("o", "p1", "p2"), m.profiles.list().map { it.id })
        assertNull(m.profiles.get("zzz"))
        val d = device("d9", "o").copy(secretHash = null, settingsJson = null, approvedAt = null, lastSeenAt = null)
        m.devices.insert(d)
        assertEquals(d, m.devices.get("d9"))
        assertEquals(device("d1", "p1"), m.devices.get("d1"))
        assertEquals(
            setOf("d1", "d9"),
            m.devices
                .list()
                .map { it.id }
                .toSet(),
        )
    }

    @Test
    fun deviceRequiresExistingProfile() {
        assertThrows(SQLiteConstraintException::class.java) { m.devices.insert(device("dx", "ghost")) }
    }

    @Test
    fun settingPutGetOverwrite() {
        assertNull(m.settings.get("k"))
        m.settings.put("k", "v1")
        assertEquals("v1", m.settings.get("k"))
        m.settings.put("k", "v2")
        assertEquals("v2", m.settings.get("k"))
    }

    @Test
    fun colorLabelPutGetOverwritePerProfile() {
        assertNull(m.colorLabels.get("p1", 1))
        m.colorLabels.put("p1", 1, "Red")
        m.colorLabels.put("p2", 1, "Other")
        assertEquals("Red", m.colorLabels.get("p1", 1))
        m.colorLabels.put("p1", 1, "Crimson")
        assertEquals("Crimson", m.colorLabels.get("p1", 1))
        assertEquals("Other", m.colorLabels.get("p2", 1))
    }

    @Test
    fun uniqueSha256IsEnforced() {
        m.books.insert(book("b1", sha = "same"))
        assertThrows(SQLiteConstraintException::class.java) { m.books.insert(book("b2", sha = "same")) }
        assertEquals(listOf("b1"), m.books.list().map { it.id })
    }

    @Test
    fun uniqueShelfNameIsEnforced() {
        m.shelves.insert(shelf("s1", "Same"))
        assertThrows(SQLiteConstraintException::class.java) { m.shelves.insert(shelf("s2", "Same")) }
        assertEquals(1, m.shelves.list().size)
    }
}
