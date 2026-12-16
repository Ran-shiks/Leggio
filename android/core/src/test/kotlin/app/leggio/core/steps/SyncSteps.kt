package app.leggio.core.steps

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Profile
import app.leggio.core.model.Role
import app.leggio.core.model.SyncChange
import app.leggio.core.model.SyncOp
import app.leggio.core.model.SyncReport
import app.leggio.core.model.SyncStatus
import app.leggio.core.service.BookVisibility
import app.leggio.core.service.ClockOffsetTracker
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.service.SyncService
import app.leggio.core.support.FakeAnnotationRepository
import app.leggio.core.support.FakeBookRepository
import app.leggio.core.support.FakeClock
import app.leggio.core.support.FakeGuestStore
import app.leggio.core.support.FakeReadingStateRepository
import app.leggio.core.support.FakeShelfRepository
import app.leggio.core.support.RecordingBus
import app.leggio.core.testing.InMemoryAppliedOps
import io.cucumber.java.Before
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import java.time.LocalDate
import java.time.ZoneOffset

/** US-5.02 (domain): the most recent change wins, deletions included, with the browser's clock corrected. */
class SyncSteps {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day: Long =
        LocalDate
            .parse("2026-12-14")
            .atStartOfDay()
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()

    private val deviceId = "dev-browser"
    private val bookId = "book-dracula"
    private val annotationId = "ann-1"
    private lateinit var clock: FakeClock
    private lateinit var annotations: FakeAnnotationRepository
    private lateinit var bus: RecordingBus
    private lateinit var sync: SyncService
    private val pending = mutableListOf<SyncOp>()
    private var browserNote: String? = null
    private var report: SyncReport? = null
    private var browserBehindMs = 0L
    private var opCounter = 0

    @Before
    fun freshSyncDomain() {
        clock = FakeClock(day + 9 * hour)
        annotations = FakeAnnotationRepository()
        bus = RecordingBus()
        val store = FakeGuestStore()
        val books = FakeBookRepository()
        store.insert(Profile(OWNER_PROFILE_ID, "Io", Role.OWNER, canDownload = true, canUpload = true, createdAt = 0))
        store.insert(Device(deviceId, OWNER_PROFILE_ID, "Browser", "hash", DeviceStatus.APPROVED, null, 0, 0, null))
        books.insert(
            Book(
                bookId,
                "sha-dracula",
                BookFormat.EPUB,
                "Dracula",
                "Bram Stoker",
                null,
                "books/$bookId.epub",
                10,
                null,
                BookSource.IMPORT,
                OWNER_PROFILE_ID,
                0,
            ),
        )
        val visibility = BookVisibility(store, books, FakeShelfRepository(), store)
        sync =
            SyncService(
                annotations,
                FakeReadingStateRepository(),
                books,
                visibility,
                InMemoryAppliedOps(),
                ClockOffsetTracker(clock),
                store.devicePort,
                bus,
                clock,
            )
        pending.clear()
        browserNote = null
        report = null
        browserBehindMs = 0
        opCounter = 0
    }

    private fun at(time: String): Long {
        val (h, m) = time.split(":").map { it.toInt() }
        return day + h * hour + m * minute
    }

    /** The stored highlight, created long before the story starts if nobody touched it yet. */
    private fun stored(): Annotation =
        annotations.get(annotationId) ?: Annotation(
            id = annotationId,
            bookId = bookId,
            profileId = OWNER_PROFILE_ID,
            kind = AnnotationKind.HIGHLIGHT,
            color = 2,
            locatorJson = """{"v":1,"kind":"range","progression":0.2}""",
            quote = "The castle is a veritable prison",
            note = null,
            createdAt = at("9:00"),
            updatedAt = at("9:00"),
            deletedAt = null,
            updatedByDeviceId = "local",
        ).also { annotations.upsert(it) }

    private fun queue(
        annotation: Annotation,
        clientTime: Long,
    ) {
        pending += SyncOp("op-${++opCounter}", SyncChange.AnnotationUpsert(annotation), clientTime)
    }

    private fun phoneNote(
        note: String,
        time: String,
    ) {
        annotations.upsert(stored().copy(note = note, updatedAt = at(time), updatedByDeviceId = "local"))
    }

    private fun browserNote(
        note: String,
        time: String,
    ) {
        browserNote = note
        queue(stored().copy(note = note, updatedAt = at(time), deletedAt = null, updatedByDeviceId = deviceId), at(time))
    }

    @Given("the note of a highlight was changed to {string} on the phone at {word}")
    fun noteChangedOnPhone(
        note: String,
        time: String,
    ) = phoneNote(note, time)

    @Given("the same note was changed to {string} on the phone at {word}")
    fun sameNoteChangedOnPhone(
        note: String,
        time: String,
    ) = phoneNote(note, time)

    @Given("the same note was changed to {string} offline in the browser at {word}")
    fun sameNoteChangedInBrowser(
        note: String,
        time: String,
    ) = browserNote(note, time)

    @Given("the note was changed to {string} offline in the browser at {word}")
    fun noteChangedInBrowser(
        note: String,
        time: String,
    ) = browserNote(note, time)

    @Given("a highlight was deleted on the phone at {word}")
    fun highlightDeletedOnPhone(time: String) {
        annotations.upsert(stored().copy(deletedAt = at(time), updatedAt = at(time), updatedByDeviceId = "local"))
    }

    @Given("the same highlight was recoloured offline in the browser at {word}")
    fun highlightRecoloured(time: String) {
        queue(stored().copy(color = 3, updatedAt = at(time), deletedAt = null, updatedByDeviceId = deviceId), at(time))
    }

    @When("the browser syncs at {word}")
    fun browserSyncs(time: String) {
        clock.time = at(time)
        report = sync.apply(OWNER_PROFILE_ID, deviceId, pending.toList())
    }

    @Then("the note is {string}")
    fun noteIs(expected: String) {
        val annotation = checkNotNull(annotations.get(annotationId))
        assertEquals(expected, annotation.note)
        val result = checkNotNull(report).results.last()
        if (expected == browserNote) {
            assertEquals(SyncStatus.APPLIED, result.status)
            assertEquals(pending.last().clientUpdatedAt, annotation.updatedAt, "updatedAt must be the time of the change, not of the sync")
        } else {
            assertEquals(SyncStatus.SUPERSEDED, result.status)
        }
    }

    @Then("the highlight stays deleted")
    fun highlightStaysDeleted() {
        val annotation = checkNotNull(annotations.get(annotationId))
        assertEquals(at("10:10"), annotation.deletedAt)
        assertEquals(2, annotation.color, "the older recolouring must not apply")
        assertEquals(SyncStatus.SUPERSEDED, checkNotNull(report).results.single().status)
        assertTrue(bus.published.none { it is DomainEvent.AnnotationChanged }, "a lost change publishes nothing")
    }

    // ---- clock offset ----

    @Given("the browser's clock is {int} minutes behind the phone")
    fun browserBehind(minutes: Int) {
        browserBehindMs = minutes * minute
    }

    @Given("the server has measured that difference from the heartbeats")
    fun serverMeasured() {
        clock.time = at("10:15")
        sync.recordHeartbeat(deviceId, clock.now() - browserBehindMs)
        assertEquals(browserBehindMs, sync.clockOffsetMs(deviceId))
    }

    @When("the browser syncs a change it timed at {word} by its own clock")
    fun syncChangeTimedByBrowser(time: String) {
        val timed = at(time)
        queue(
            Annotation(
                id = "ann-new",
                bookId = bookId,
                profileId = OWNER_PROFILE_ID,
                kind = AnnotationKind.HIGHLIGHT,
                color = 2,
                locatorJson = """{"v":1,"kind":"range","progression":0.3}""",
                quote = "a new highlight",
                note = null,
                createdAt = timed,
                updatedAt = timed,
                deletedAt = null,
                updatedByDeviceId = deviceId,
            ),
            timed,
        )
        clock.time = at("10:20")
        report = sync.apply(OWNER_PROFILE_ID, deviceId, pending.toList())
    }

    @Then("the server treats the change as made at {word}")
    fun treatedAs(time: String) {
        val result = checkNotNull(report).results.single()
        assertEquals(SyncStatus.APPLIED, result.status)
        assertEquals(at(time), result.effectiveAt)
        assertEquals(browserBehindMs, checkNotNull(report).clockOffsetMs)
        val stored = checkNotNull(annotations.get("ann-new"))
        assertEquals(at(time), stored.updatedAt)
        assertNull(stored.deletedAt)
    }
}
