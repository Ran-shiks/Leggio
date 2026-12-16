package app.leggio.core.support

import app.leggio.core.MessageCatalog
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.Message
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Shelf
import app.leggio.core.service.BookDeleter
import app.leggio.core.service.BookEditor
import app.leggio.core.service.BootstrapService
import app.leggio.core.service.ImportCandidate
import app.leggio.core.service.ImportReport
import app.leggio.core.service.ImportService
import app.leggio.core.service.LibraryQuery
import app.leggio.core.service.LibraryService
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.service.ReadingService
import app.leggio.core.service.ShelfService
import java.time.LocalDate
import java.time.ZoneOffset

/** Everything one scenario shares: fakes, services and what the last action produced. Reset before each scenario. */
object World {
    lateinit var books: FakeBookRepository
    lateinit var shelves: FakeShelfRepository
    lateinit var states: FakeReadingStateRepository
    lateinit var profiles: FakeProfileRepository
    lateinit var devices: FakeDeviceRepository
    lateinit var settings: FakeSettingRepository
    lateinit var colorLabels: FakeColorLabelRepository
    lateinit var store: FakeBookFileStore
    lateinit var pdf: FakePdfInspector
    lateinit var clock: FakeClock
    lateinit var ids: FakeIdGenerator

    lateinit var importService: ImportService
    lateinit var library: LibraryService
    lateinit var shelfService: ShelfService
    lateinit var editor: BookEditor
    lateinit var deleter: BookDeleter
    lateinit var reading: ReadingService
    lateinit var bootstrap: BootstrapService

    /** Files "on the phone", by name, in the order they were given. */
    val files = linkedMapOf<String, ByteArray>()
    var lastFileName: String = ""
    var lastReport: ImportReport? = null
    var messages: List<Message> = emptyList()
    var currentBookId: String? = null
    var query = LibraryQuery()
    var results: List<String> = emptyList()

    /** True once a "When" step has run; steps worded the same for setup and check use it to tell which one they are. */
    var acted = false

    val catalog: MessageCatalog get() = MessageCatalog.load("en")

    fun reset() {
        books = FakeBookRepository()
        shelves = FakeShelfRepository()
        states = FakeReadingStateRepository()
        books.onCascadeDelete = { id ->
            shelves.setBookShelves(id, emptyList())
            states.removeBook(id)
        }
        profiles = FakeProfileRepository()
        devices = FakeDeviceRepository()
        settings = FakeSettingRepository()
        colorLabels = FakeColorLabelRepository()
        store = FakeBookFileStore()
        pdf = FakePdfInspector()
        clock = FakeClock(day("2026-12-14") + 10 * HOUR)
        ids = FakeIdGenerator()
        importService = ImportService(books, store, pdf, clock, ids)
        library = LibraryService(books, shelves, states)
        shelfService = ShelfService(shelves, clock, ids)
        editor = BookEditor(books, store)
        deleter = BookDeleter(books, store)
        reading = ReadingService(states, books, clock)
        bootstrap = BootstrapService(profiles, devices, settings, colorLabels, clock)
        files.clear()
        lastFileName = ""
        lastReport = null
        messages = emptyList()
        currentBookId = null
        query = LibraryQuery()
        results = emptyList()
        acted = false
    }

    fun day(iso: String): Long =
        LocalDate
            .parse(iso)
            .atStartOfDay()
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()

    fun register(
        name: String,
        bytes: ByteArray = TestFiles.named(name),
    ) {
        files[name] = bytes
        lastFileName = name
    }

    fun candidate(name: String): ImportCandidate {
        val bytes = files.getOrPut(name) { TestFiles.named(name) }
        lastFileName = name
        return ImportCandidate(name) { bytes.inputStream() }
    }

    fun import(vararg names: String): ImportReport {
        acted = true
        val report = importService.import(names.map { candidate(it) })
        lastReport = report
        messages = report.skipped.map { it.message }
        report.imported.lastOrNull()?.let { currentBookId = it.id }
        return report
    }

    fun text(message: Message): String = catalog.format(message)

    fun book(title: String): Book = books.list().first { it.title == title }

    fun currentBook(): Book = books.get(checkNotNull(currentBookId) { "no current book" })!!

    /** Puts a book straight into the fakes, with its file stored, as if it had been imported earlier. */
    fun seedBook(
        title: String,
        author: String = "",
        addedAt: Long = day("2026-11-01"),
        bytes: ByteArray = TestFiles.named("${title.lowercase().replace(' ', '-')}.epub"),
        withCover: Boolean = false,
    ): Book {
        val id = ids.newId()
        val path = store.saveBook(id, "epub", bytes.inputStream())
        val cover = if (withCover) store.saveCover(id, TestFiles.jpeg()) else null
        val book =
            Book(
                id = id,
                sha256 = TestFiles.sha256(bytes),
                format = BookFormat.EPUB,
                title = title,
                author = author,
                coverPath = cover,
                filePath = path,
                sizeBytes = bytes.size.toLong(),
                hasText = null,
                source = BookSource.IMPORT,
                addedByProfileId = OWNER_PROFILE_ID,
                addedAt = addedAt,
            )
        books.insert(book)
        currentBookId = id
        return book
    }

    fun ensureBook(title: String): Book = books.list().firstOrNull { it.title == title } ?: seedBook(title)

    fun seedState(
        book: Book,
        status: ReadingStatus,
        progression: Double,
        lastOpenedAt: Long?,
        locatorJson: String? = locator(progression),
    ) {
        states.upsert(
            ReadingState(
                profileId = OWNER_PROFILE_ID,
                bookId = book.id,
                locatorJson = locatorJson,
                progression = progression,
                status = status,
                lastOpenedAt = lastOpenedAt,
                updatedAt = lastOpenedAt ?: 0L,
                updatedByDeviceId = "local",
            ),
        )
    }

    fun seedShelf(name: String): Shelf {
        val shelf = Shelf(ids.newId(), name, shelves.list().size, clock.now())
        shelves.insert(shelf)
        return shelf
    }

    fun shelf(name: String): Shelf = shelves.list().first { it.name == name }

    fun putOnShelf(
        bookTitle: String,
        shelfName: String,
    ) {
        val book = ensureBook(bookTitle)
        val shelf = shelf(shelfName)
        shelves.setBookShelves(book.id, shelves.shelfIds(book.id) + shelf.id)
    }

    fun statusOf(title: String): ReadingStatus = states.get(OWNER_PROFILE_ID, book(title).id)?.status ?: ReadingStatus.TO_READ

    fun locator(progression: Double) = """{"v":1,"kind":"position","epub":{"cfi":"epubcfi(/6/4)"},"pdf":null,"progression":$progression}"""

    fun parseStatus(text: String): ReadingStatus =
        when (text.trim().lowercase()) {
            "to read" -> ReadingStatus.TO_READ
            "reading" -> ReadingStatus.READING
            "finished" -> ReadingStatus.FINISHED
            else -> error("unknown status $text")
        }

    private const val HOUR = 3_600_000L
}
