package app.leggio.core.steps

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Outcome
import app.leggio.core.model.Profile
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Role
import app.leggio.core.model.Session
import app.leggio.core.service.AccessService
import app.leggio.core.service.GuestService
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.support.CountingRandom
import app.leggio.core.support.FakeApprovals
import app.leggio.core.support.FakeClock
import app.leggio.core.support.FakeGuestStore
import app.leggio.core.support.FakeIdGenerator
import app.leggio.core.support.FakeServerSettings
import app.leggio.core.support.FakeSessions
import app.leggio.core.support.FakeShelfRepository
import app.leggio.core.support.PlainHasher
import app.leggio.core.support.RecordingBus
import app.leggio.core.support.SilentNotifier
import io.cucumber.java.Before
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

/** US-4.07 (domain): deleting a guest removes everything the guest wrote and owns, and nothing of the admin. */
class GuestSteps {
    private lateinit var store: FakeGuestStore
    private lateinit var sessions: FakeSessions
    private lateinit var bus: RecordingBus
    private lateinit var service: GuestService
    private val guestIds = linkedMapOf<String, String>()
    private val deviceIds = linkedMapOf<String, String>()
    private var shownImpact = ""

    @Before
    fun freshGuestDomain() {
        val clock = FakeClock(1_797_328_800_000L)
        val ids = FakeIdGenerator()
        store = FakeGuestStore()
        sessions = FakeSessions()
        bus = RecordingBus()
        val access =
            AccessService(
                store.devicePort,
                FakeApprovals(),
                sessions,
                FakeServerSettings(),
                SilentNotifier(),
                CountingRandom(),
                PlainHasher(),
                clock,
                ids,
            )
        service =
            GuestService(
                store,
                store,
                store.devicePort,
                store,
                store,
                store,
                store,
                sessions,
                FakeShelfRepository(),
                access,
                bus,
                clock,
                ids,
            )
        guestIds.clear()
        deviceIds.clear()
        shownImpact = ""
        store.insert(Profile(OWNER_PROFILE_ID, "Io", Role.OWNER, canDownload = true, canUpload = true, createdAt = 0))
    }

    private fun annotation(
        id: String,
        profile: String,
        note: String?,
    ) = Annotation(
        id = id,
        bookId = "book-emma",
        profileId = profile,
        kind = AnnotationKind.HIGHLIGHT,
        color = 2,
        locatorJson = """{"v":1,"kind":"range","progression":0.2}""",
        quote = "quote $id",
        note = note,
        createdAt = 1,
        updatedAt = 1,
        deletedAt = null,
        updatedByDeviceId = "dev-$profile",
    )

    @Given("{string} has {int} highlights and {int} notes and {int} device")
    fun guestWithData(
        name: String,
        highlights: Int,
        notes: Int,
        devices: Int,
    ) {
        assertEquals(1, devices)
        val id = "guest-$name"
        guestIds[name] = id
        store.insert(Profile(id, name, Role.GUEST, canDownload = true, canUpload = false, createdAt = 1))
        val deviceId = "dev-$name"
        deviceIds[name] = deviceId
        store.insert(Device(deviceId, id, "$name's laptop", "hash", DeviceStatus.APPROVED, null, 1, 1, 1))
        // Notes are highlights that carry a note: 8 highlights, 2 of them with a note.
        repeat(highlights) { store.addAnnotation(annotation("$name-h$it", id, if (it < notes) "note $it" else null)) }
        // A deleted highlight is not counted, but is physically removed too.
        store.addAnnotation(annotation("$name-gone", id, null).copy(deletedAt = 5))
        store.addState(ReadingState(id, "book-emma", """{"progression":0.2}""", 0.2, ReadingStatus.READING, 1, 1, deviceId))
        store.addLabel(id, 1, "Funny")
        store.setShelves(id, listOf("shelf-novels"))
        store.setGuests("book-emma", listOf(id))
        sessions.put(Session("tok-$name", deviceId, id, Role.GUEST, 1))
        // The admin's own data must survive.
        store.addAnnotation(annotation("admin-h0", OWNER_PROFILE_ID, "admin note"))
        store.addState(ReadingState(OWNER_PROFILE_ID, "book-emma", """{"progression":0.6}""", 0.6, ReadingStatus.READING, 1, 1, "local"))
        store.addLabel(OWNER_PROFILE_ID, 1, "Important")
    }

    @When("I delete the guest {string} and confirm {string}")
    fun deleteAndConfirm(
        name: String,
        confirmation: String,
    ) {
        val id = guestIds.getValue(name)
        val impact = checkNotNull(service.impact(id)) { "no impact for $name" }
        shownImpact = "${impact.highlights} highlights and ${impact.notes} notes will be deleted"
        assertEquals(confirmation, shownImpact)
        assertEquals(1, impact.devices)
        val outcome = service.delete(id)
        assertTrue(outcome is Outcome.Ok, "delete failed: $outcome")
    }

    @Then("the profile {string}, his device, positions and annotations no longer exist")
    fun everythingGone(name: String) {
        val id = guestIds.getValue(name)
        assertNull(store.get(id), "the profile must be gone")
        assertTrue(service.list().none { it.profile.id == id })
        assertNull(service.get(id))
        assertNull(store.device(deviceIds.getValue(name)), "the device row must be gone")
        assertTrue(store.devicesOf(id).isEmpty())
        assertTrue(store.statesOf(id).isEmpty(), "positions must be gone")
        assertTrue(store.allAnnotationsOf(id).isEmpty(), "annotations (also the logically deleted) must be gone")
        assertTrue(store.labelsOf(id).isEmpty(), "colour names must be gone")
        assertTrue(store.shelfIds(id).isEmpty())
        assertTrue(store.overlayRowsOf(id).isEmpty())
        assertTrue(sessions.list().none { it.deviceId == deviceIds.getValue(name) }, "the device's session must be closed")
        assertTrue(
            bus.published.any { it is DomainEvent.SessionRevoked && it.deviceId == deviceIds.getValue(name) },
            "the device must receive session.revoked: ${bus.published}",
        )
        // The admin keeps everything.
        assertNotNull(store.get(OWNER_PROFILE_ID))
        assertEquals(1, store.allAnnotationsOf(OWNER_PROFILE_ID).size)
        assertEquals(1, store.statesOf(OWNER_PROFILE_ID).size)
        assertEquals(mapOf(1 to "Important"), store.labelsOf(OWNER_PROFILE_ID))
    }
}
