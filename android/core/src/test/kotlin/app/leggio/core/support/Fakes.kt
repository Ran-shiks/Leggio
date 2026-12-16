package app.leggio.core.support

import app.leggio.core.model.Book
import app.leggio.core.model.Device
import app.leggio.core.model.Profile
import app.leggio.core.model.ReadingState
import app.leggio.core.model.Shelf
import app.leggio.core.port.BookFileStore
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.ColorLabelRepository
import app.leggio.core.port.DeviceRepository
import app.leggio.core.port.IdGenerator
import app.leggio.core.port.PdfInfo
import app.leggio.core.port.PdfInspector
import app.leggio.core.port.ProfileRepository
import app.leggio.core.port.ReadingStateRepository
import app.leggio.core.port.SettingRepository
import app.leggio.core.port.ShelfRepository
import java.io.ByteArrayInputStream
import java.io.InputStream

/** In-memory ports. They enforce the same constraints as the database (unique keys), so a wrong service fails loudly. */
class FakeBookRepository : BookRepository {
    private val rows = linkedMapOf<String, Book>()

    override fun get(id: String): Book? = rows[id]

    override fun findBySha256(sha256: String): Book? = rows.values.firstOrNull { it.sha256 == sha256 }

    override fun list(): List<Book> = rows.values.toList()

    override fun insert(book: Book) {
        check(book.id !in rows) { "duplicate book id ${book.id}" }
        check(findBySha256(book.sha256) == null) { "duplicate sha256 ${book.sha256}" }
        rows[book.id] = book
    }

    override fun update(book: Book) {
        check(book.id in rows) { "no book ${book.id}" }
        rows[book.id] = book
    }

    /** Models the database's ON DELETE CASCADE from `book` to its dependents (see BookRepository.delete). */
    var onCascadeDelete: (String) -> Unit = {}

    override fun delete(id: String) {
        rows.remove(id)
        onCascadeDelete(id)
    }
}

class FakeShelfRepository : ShelfRepository {
    private val rows = linkedMapOf<String, Shelf>()
    private val links = linkedSetOf<Pair<String, String>>() // bookId to shelfId

    override fun list(): List<Shelf> = rows.values.sortedBy { it.sortOrder }

    override fun insert(shelf: Shelf) {
        check(shelf.id !in rows) { "duplicate shelf id" }
        check(rows.values.none { it.name == shelf.name }) { "duplicate shelf name ${shelf.name}" }
        rows[shelf.id] = shelf
    }

    override fun update(shelf: Shelf) {
        check(shelf.id in rows) { "no shelf ${shelf.id}" }
        check(rows.values.none { it.id != shelf.id && it.name == shelf.name }) { "duplicate shelf name ${shelf.name}" }
        rows[shelf.id] = shelf
    }

    override fun delete(id: String) {
        rows.remove(id)
        links.removeAll { it.second == id }
    }

    override fun bookIds(shelfId: String): List<String> = links.filter { it.second == shelfId }.map { it.first }

    override fun shelfIds(bookId: String): List<String> = links.filter { it.first == bookId }.map { it.second }

    override fun setBookShelves(
        bookId: String,
        shelfIds: List<String>,
    ) {
        links.removeAll { it.first == bookId }
        shelfIds.forEach {
            check(it in rows) { "no shelf $it" }
            links.add(bookId to it)
        }
    }
}

class FakeReadingStateRepository : ReadingStateRepository {
    private val rows = linkedMapOf<Pair<String, String>, ReadingState>()

    override fun get(
        profileId: String,
        bookId: String,
    ): ReadingState? = rows[profileId to bookId]

    override fun listForProfile(profileId: String): List<ReadingState> = rows.values.filter { it.profileId == profileId }

    override fun upsert(state: ReadingState) {
        rows[state.profileId to state.bookId] = state
    }

    fun removeBook(bookId: String) {
        rows.keys.removeAll { it.second == bookId }
    }

    /** Test helper: what the database still holds for a book, whatever the profile. */
    fun forBook(bookId: String): List<ReadingState> = rows.values.filter { it.bookId == bookId }
}

class FakeProfileRepository : ProfileRepository {
    private val rows = linkedMapOf<String, Profile>()

    override fun get(id: String): Profile? = rows[id]

    override fun list(): List<Profile> = rows.values.toList()

    override fun insert(profile: Profile) {
        check(profile.id !in rows) { "duplicate profile ${profile.id}" }
        rows[profile.id] = profile
    }
}

class FakeDeviceRepository : DeviceRepository {
    private val rows = linkedMapOf<String, Device>()

    override fun get(id: String): Device? = rows[id]

    override fun list(): List<Device> = rows.values.toList()

    override fun insert(device: Device) {
        check(device.id !in rows) { "duplicate device ${device.id}" }
        rows[device.id] = device
    }
}

class FakeSettingRepository : SettingRepository {
    private val rows = linkedMapOf<String, String>()

    override fun get(key: String): String? = rows[key]

    override fun put(
        key: String,
        value: String,
    ) {
        rows[key] = value
    }
}

class FakeColorLabelRepository : ColorLabelRepository {
    private val rows = linkedMapOf<Pair<String, Int>, String>()

    override fun get(
        profileId: String,
        color: Int,
    ): String? = rows[profileId to color]

    override fun put(
        profileId: String,
        color: Int,
        name: String,
    ) {
        rows[profileId to color] = name
    }
}

class FakeBookFileStore : BookFileStore {
    private val files = linkedMapOf<String, ByteArray>()

    override fun saveBook(
        bookId: String,
        extension: String,
        content: InputStream,
    ): String {
        val path = "books/$bookId.$extension"
        files[path] = content.use { it.readBytes() }
        return path
    }

    override fun saveCover(
        bookId: String,
        jpeg: ByteArray,
    ): String {
        val path = "covers/$bookId.jpg"
        files[path] = jpeg
        return path
    }

    override fun open(path: String): InputStream = ByteArrayInputStream(files.getValue(path))

    override fun exists(path: String): Boolean = path in files

    override fun delete(path: String) {
        files.remove(path)
    }

    fun bytes(path: String): ByteArray = files.getValue(path)

    fun paths(): Set<String> = files.keys.toSet()
}

class FakeClock(
    var time: Long = 0L,
) : Clock {
    override fun now(): Long = time
}

class FakeIdGenerator : IdGenerator {
    private var counter = 0

    override fun newId(): String = "id-${++counter}"
}

/**
 * Reads what a PDF says about itself straight from the bytes (Info dictionary, text operators, page objects),
 * the way a simple parser would. Nothing depends on a file name.
 */
class FakePdfInspector : PdfInspector {
    override fun inspect(content: InputStream): PdfInfo? {
        val text = String(content.use { it.readBytes() }, Charsets.ISO_8859_1)
        if (!text.startsWith("%PDF-") || !text.contains("%%EOF")) return null
        return PdfInfo(
            title = infoString(text, "Title"),
            author = infoString(text, "Author"),
            hasText = Regex("""\)\s*Tj|\]\s*TJ""").containsMatchIn(text),
            pageCount = Regex("""/Type\s*/Page(?![A-Za-z])""").findAll(text).count(),
        )
    }

    override fun renderFirstPage(content: InputStream): ByteArray? {
        val bytes = content.use { it.readBytes() }
        if (inspect(ByteArrayInputStream(bytes)) == null) return null
        return RENDERED_PAGE_ONE_PREFIX + bytes.size.toString().toByteArray()
    }

    private fun infoString(
        pdf: String,
        key: String,
    ): String? {
        val literal = Regex("""/$key\s*\(((?:\\.|[^\\)])*)\)""").find(pdf)?.groupValues?.get(1)
        if (literal != null) return literal.replace(Regex("""\\(.)""")) { it.groupValues[1] }.ifBlank { null }
        val hex = Regex("""/$key\s*<([0-9A-Fa-f\s]+)>""").find(pdf)?.groupValues?.get(1) ?: return null
        val raw =
            hex
                .filter { !it.isWhitespace() }
                .chunked(2)
                .map { it.toInt(16).toByte() }
                .toByteArray()
        val decoded =
            if (raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()) {
                String(raw, 2, raw.size - 2, Charsets.UTF_16BE)
            } else {
                String(raw, Charsets.ISO_8859_1)
            }
        return decoded.ifBlank { null }
    }

    companion object {
        val RENDERED_PAGE_ONE_PREFIX = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + "page1:".toByteArray()
    }
}
