package app.leggio.server.testing

import app.leggio.core.model.Annotation
import app.leggio.core.model.Book
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.LibraryEntry
import app.leggio.core.model.Shelf
import app.leggio.core.model.StopReason
import app.leggio.core.port.BookRepository
import app.leggio.core.port.DomainEventBus
import app.leggio.core.service.AccessService
import app.leggio.core.service.AnnotationService
import app.leggio.core.service.ImportCandidate
import app.leggio.core.service.ImportService
import app.leggio.core.service.LibraryQuery
import app.leggio.core.service.LibraryService
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.service.ReadingService
import app.leggio.core.service.ShelfService
import app.leggio.core.testing.FakeNetworkAddressProvider
import app.leggio.server.LeggioServer
import app.leggio.server.ServerDeps
import java.io.ByteArrayInputStream
import java.io.File

/** Every in-memory port of one test server, so a test can seed or inspect storage directly. */
class TestRepositories(
    settings: app.leggio.core.model.ServerSettings,
) {
    val books = FakeBookRepository()
    val shelves = FakeShelfRepository()
    val states = FakeReadingStateRepository()
    val profiles = FakeProfileRepository()
    val devices = InMemoryDeviceAccessRepository()
    val settings = FakeSettingRepository()
    val colorLabels = FakeColorLabelRepository()
    val files = FakeBookFileStore()
    val pdf = FakePdfInspector()
    val annotations = FakeAnnotationRepository()
    val deviceSettings = FakeDeviceSettingsRepository()
    val approvals = InMemoryApprovalRepository()
    val sessions = InMemorySessionRepository()
    val serverSettings = InMemoryServerSettingsRepository(settings)

    /** T4: guest shelf access, owner overlays, profile edits and removal; all T4 ports on one store. */
    val guestStore = InMemoryGuestStore(profiles, devices, states, annotations, colorLabels)

    init {
        books.onCascadeDelete = { id ->
            states.removeBook(id)
        }
    }
}

/**
 * A server on a random port plus handles to everything around it. Start it with [start], talk to it with [client].
 * A fresh instance per scenario keeps scenarios independent.
 */
class TestServer internal constructor(
    val server: LeggioServer,
    val deps: ServerDeps,
    val repos: TestRepositories,
    /** Move time with `clock.advanceMinutes(2)`. The server reads time only through this clock. */
    val clock: FakeClock,
    val random: FakeAccessRandom,
    /** What the phone would show: arrived requests, closed requests. */
    val approvals: FakeApprovalNotifier,
    val network: FakeNetworkAddressProvider,
    val bus: DomainEventBus,
    /** Everything the phone's owner does by hand: approve, reject, import, read, highlight. */
    val phone: PhoneSide,
    /** Reasons passed to `ServerDeps.onStopRequested` (the app would stop the foreground service). */
    val stopRequests: List<StopReason>,
    /** T5: what the phone's notification shows for the idle warning. */
    val idleNotices: FakeIdleNotifier,
    /** T5: how many times `ServerDeps.onRestored` was called (a restore asks the app to restart the server). */
    val restoreCount: java.util.concurrent.atomic.AtomicInteger,
) {
    val port: Int get() = server.boundPort
    val baseUrl: String get() = "http://127.0.0.1:$port"

    /** The code of the current run (null before [start]). */
    val accessCode: String? get() = deps.access.currentCode()

    /** Starts the server like the app does: new access code first, then the HTTP engine. */
    fun start(): TestServer {
        deps.access.startServer()
        server.start()
        return this
    }

    /** What happens when the user taps Stop on the phone. */
    fun stopFromPhone() = server.stop(StopReason.STOP)

    /** Hard stop without events or access-service clean-up; also call it in `After` hooks. */
    fun close() = server.stopNow()

    /** A client whose requests appear to come from [remoteAddress]. Cookies are kept per client. */
    fun client(remoteAddress: String = "192.168.1.50"): TestClient = TestClient(baseUrl, remoteAddress)
}

/** The phone's own actions, as the phone's services do them. Events are published here the way the app wires them. */
class PhoneSide internal constructor(
    private val deps: ServerDeps,
    private val repos: TestRepositories,
    private val reading: ReadingService,
    private val annotations: AnnotationService,
    private val library: LibraryService,
    private val shelves: ShelfService,
    private val importer: ImportService,
    private val access: AccessService,
    private val bus: DomainEventBus,
) {
    // ---- approvals (never exposed over HTTP) ----
    fun pendingRequests() = access.pendingRequests()

    fun approveAsAdmin(requestId: String) = access.approveAsAdmin(requestId)

    /** T4: the phone's "Guest" button. Creates the guest profile named after the request (see `GuestService`). */
    fun approveAsGuest(requestId: String) = deps.guests.approveAsGuest(requestId)

    // ---- guests (what the phone's guest screens do) ----
    val guests get() = deps.guests

    /** Phone: share shelves with a guest (replaces the set; publishes `library.changed` for that guest). */
    fun shareShelves(
        guestProfileId: String,
        shelfIds: List<String>,
    ) = deps.guests.setShelves(guestProfileId, shelfIds)

    fun setGuestPermissions(
        guestProfileId: String,
        canDownload: Boolean? = null,
        canUpload: Boolean? = null,
    ) = deps.guests.update(guestProfileId, canDownload = canDownload, canUpload = canUpload)

    fun deleteGuest(guestProfileId: String) = deps.guests.delete(guestProfileId)

    /** Phone only: "Make admin" on a guest's device. */
    fun promoteDevice(deviceId: String) = deps.guests.promoteDevice(deviceId)

    fun reject(requestId: String) = access.reject(requestId)

    // ---- library ----
    fun importFile(
        fileName: String,
        bytes: ByteArray,
    ): List<Book> {
        val report = importer.import(listOf(ImportCandidate(fileName) { ByteArrayInputStream(bytes) }))
        if (report.imported.isNotEmpty()) bus.publish(DomainEvent.LibraryChanged(OWNER_PROFILE_ID))
        return report.imported
    }

    /** Imports a generated fixture such as "dracula.epub" (python3 features/fixtures/make_fixtures.py). */
    fun importFixture(name: String): Book = importFile(name, Fixtures.bytes(name)).single()

    fun library(query: LibraryQuery = LibraryQuery()): List<LibraryEntry> = library.query(query)

    fun createShelf(name: String): Shelf {
        val outcome = shelves.create(name)
        bus.publish(DomainEvent.LibraryChanged(OWNER_PROFILE_ID))
        return (outcome as app.leggio.core.model.Outcome.Ok).value
    }

    fun shelfNames(): List<String> = shelves.list().map { it.name }

    // ---- reading ----
    fun readUpTo(
        bookId: String,
        locatorJson: String,
        progression: Double,
    ) {
        reading.savePosition(bookId, locatorJson, progression)
        bus.publish(
            DomainEvent.StateChanged(OWNER_PROFILE_ID, bookId, locatorJson, progression, "local", "Phone"),
        )
    }

    fun saveAnnotation(annotation: Annotation): Annotation {
        val saved = annotations.save(annotation)
        bus.publish(DomainEvent.AnnotationChanged(saved))
        return saved
    }

    fun deleteAnnotation(annotation: Annotation) {
        annotations.delete(annotation.id)
        bus.publish(DomainEvent.AnnotationDeleted(annotation.id, annotation.bookId, OWNER_PROFILE_ID))
    }

    fun annotationsOf(bookId: String): List<Annotation> = annotations.list(bookId)

    /** T4: announces an annotation written for another profile (demo routes), as the server does for its own writes. */
    fun announceAnnotation(annotation: Annotation) = bus.publish(DomainEvent.AnnotationChanged(annotation))

    fun announceState(
        profileId: String,
        bookId: String,
        locatorJson: String,
        progression: Double,
    ) = bus.publish(DomainEvent.StateChanged(profileId, bookId, locatorJson, progression, "local", "Phone"))

    val books: BookRepository get() = repos.books
}

/** Locates the generated fixture books (`-Dleggio.fixtures`, set by the Gradle test task). */
object Fixtures {
    val directory: File =
        File(System.getProperty("leggio.fixtures") ?: "features/fixtures/generated")

    fun file(name: String): File =
        File(directory, name).also {
            check(it.exists()) { "missing fixture $name: run python3 features/fixtures/make_fixtures.py" }
        }

    fun bytes(name: String): ByteArray = file(name).readBytes()
}
