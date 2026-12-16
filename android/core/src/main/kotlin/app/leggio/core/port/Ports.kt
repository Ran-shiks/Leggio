package app.leggio.core.port

import app.leggio.core.model.Book
import app.leggio.core.model.Device
import app.leggio.core.model.Profile
import app.leggio.core.model.ReadingState
import app.leggio.core.model.Shelf
import java.io.InputStream

/** Storage interfaces. `data` implements them with Room; tests use in-memory fakes. All calls are blocking. */
interface BookRepository {
    fun get(id: String): Book?

    fun findBySha256(sha256: String): Book?

    fun list(): List<Book>

    fun insert(book: Book)

    fun update(book: Book)

    /** Removes the book and its shelf links, reading states, annotations (cascade). */
    fun delete(id: String)
}

interface ShelfRepository {
    fun list(): List<Shelf>

    fun insert(shelf: Shelf)

    fun update(shelf: Shelf)

    fun delete(id: String)

    fun bookIds(shelfId: String): List<String>

    fun shelfIds(bookId: String): List<String>

    fun setBookShelves(
        bookId: String,
        shelfIds: List<String>,
    )
}

interface ReadingStateRepository {
    fun get(
        profileId: String,
        bookId: String,
    ): ReadingState?

    fun listForProfile(profileId: String): List<ReadingState>

    fun upsert(state: ReadingState)
}

interface ProfileRepository {
    fun get(id: String): Profile?

    fun list(): List<Profile>

    fun insert(profile: Profile)
}

interface DeviceRepository {
    fun get(id: String): Device?

    fun list(): List<Device>

    fun insert(device: Device)
}

interface SettingRepository {
    fun get(key: String): String?

    fun put(
        key: String,
        value: String,
    )
}

interface ColorLabelRepository {
    fun get(
        profileId: String,
        color: Int,
    ): String?

    fun put(
        profileId: String,
        color: Int,
        name: String,
    )
}

/** Where book files and covers live (`filesDir/books/<id>.<ext>`, `filesDir/covers/<id>.jpg`). */
interface BookFileStore {
    /** Copies the stream into private storage and returns the stored path. */
    fun saveBook(
        bookId: String,
        extension: String,
        content: InputStream,
    ): String

    fun saveCover(
        bookId: String,
        jpeg: ByteArray,
    ): String

    fun open(path: String): InputStream

    fun exists(path: String): Boolean

    fun delete(path: String)
}

data class PdfInfo(
    val title: String?,
    val author: String?,
    val hasText: Boolean,
    val pageCount: Int,
)

/** Android implements this with PdfBox-Android and PdfRenderer; `core` stays free of Android classes. */
interface PdfInspector {
    /** Returns null when the stream is not a readable PDF. */
    fun inspect(content: InputStream): PdfInfo?

    /** JPEG of page 1, or null if it cannot be rendered. */
    fun renderFirstPage(content: InputStream): ByteArray?
}

interface Clock {
    fun now(): Long
}

interface IdGenerator {
    fun newId(): String
}
