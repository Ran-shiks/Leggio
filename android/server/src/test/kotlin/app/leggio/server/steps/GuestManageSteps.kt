package app.leggio.server.steps

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Role
import app.leggio.server.support.GuestWorld
import app.leggio.server.support.KnownDevice
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import app.leggio.server.testing.SeededDevice
import app.leggio.server.testing.TestClient
import app.leggio.server.testing.TestEventSocket
import app.leggio.server.testing.enter
import app.leggio.server.testing.seedAdminDevice
import app.leggio.server.testing.seedGuest
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

/** US-4.07: moving an admin device to guest, revoking a guest's device. (Deleting a guest is a @domain scenario.) */
class GuestManageSteps {
    private var office: SeededDevice? = null
    private var officeBrowser: TestClient? = null
    private var officeSocket: TestEventSocket? = null
    private var marcoAnnotationId: String = ""

    // ---- move an admin device to guest ----

    @Given("the device {string} belongs to the admin")
    fun deviceBelongsToAdmin(label: String) {
        val device = t.seedAdminDevice(label)
        office = device
        val browser = t.enter(device, ServerWorld.nextIp())
        officeBrowser = browser
        officeSocket = browser.events().also { GuestWorld.sockets += it }
        assertEquals("owner", GuestWorld.field(browser.get("/api/v1/me"), "role"))
    }

    @When("I move {string} to guest with the name {string}")
    fun moveToGuest(
        label: String,
        name: String,
    ) {
        val device = checkNotNull(office)
        assertEquals(label, device.label)
        ServerWorld.last = GuestWorld.admin().postJson("/api/v1/devices/${device.deviceId}/demote", """{"name":"$name"}""")
    }

    @Then("a guest profile {string} exists with {string} as its device")
    fun guestProfileExists(
        name: String,
        deviceLabel: String,
    ) {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(200, r.status, r.text)
        assertEquals(name, GuestWorld.field(r, "name"))
        val profile =
            t.repos.profiles
                .list()
                .single { it.name == name }
        assertEquals(Role.GUEST, profile.role)
        assertTrue(!profile.canDownload && !profile.canUpload)
        val device = checkNotNull(t.repos.devices.get(checkNotNull(office).deviceId))
        assertEquals(profile.id, device.profileId)
        assertEquals(deviceLabel, device.label)
        assertEquals(DeviceStatus.APPROVED, device.status)
        val listed = GuestWorld.admin().get("/api/v1/profiles")
        assertEquals(200, listed.status, listed.text)
        val entry = GuestWorld.array(listed).single { it.jsonObject["name"]!!.jsonPrimitive.content == name }.jsonObject
        assertEquals(profile.id, entry["id"]!!.jsonPrimitive.content)
        assertTrue(listed.text.contains(deviceLabel), listed.text)
        // Nothing of the admin was copied to the new guest.
        assertTrue(
            t.repos.states
                .listForProfile(profile.id)
                .isEmpty(),
        )
        assertTrue(
            t.repos.guestStore
                .annotationsOf(profile.id)
                .isEmpty(),
        )
    }

    @Then("{string} is signed out and enters as {string} next time")
    fun signedOutAndEntersAs(
        label: String,
        name: String,
    ) {
        val device = checkNotNull(office)
        assertEquals(label, device.label)
        officeSocket!!.awaitEvent("session.revoked", 3_000)
        val old = checkNotNull(officeBrowser).get("/api/v1/me")
        assertEquals(401, old.status, old.text)
        assertEquals("unauthorized", old.errorCode())
        val again = t.client(ServerWorld.nextIp())
        val r = again.join(ServerWorld.currentCode(), deviceId = device.deviceId, deviceSecret = device.deviceSecret)
        assertEquals(200, r.status, r.text)
        assertTrue(t.approvals.shown.isEmpty(), "no new approval request")
        val me = again.get("/api/v1/me")
        assertEquals("guest", GuestWorld.field(me, "role"), me.text)
        assertEquals(
            name,
            me
                .json()
                .jsonObject["profile"]!!
                .jsonObject["name"]!!
                .jsonPrimitive.content,
        )
    }

    // ---- revoke a guest's device ----

    @Given("{string} is connected from {string}")
    fun guestConnectedFrom(
        guest: String,
        label: String,
    ) {
        val seeded = t.seedGuest(guest, deviceLabel = label)
        GuestWorld.guests[guest] = seeded
        val known = KnownDevice(seeded.deviceId, label, seeded.deviceSecret)
        ServerWorld.knownDevices[label] = known
        val client = ServerWorld.connect(known, withSocket = true)
        GuestWorld.clients[guest] = client
        val me = client.get("/api/v1/me")
        assertEquals("guest", GuestWorld.field(me, "role"), "the device must be in as a guest: ${me.text}")
        // Marco has one annotation, to check that a revoke keeps what he wrote.
        val now = t.clock.now()
        val book = GuestWorld.bookId("Emma")
        marcoAnnotationId = "ann-marco-kept"
        t.repos.annotations.upsert(
            Annotation(
                marcoAnnotationId,
                book,
                seeded.profile.id,
                AnnotationKind.HIGHLIGHT,
                2,
                GuestWorld.locator(0.2).toString(),
                "Kept after revoke",
                null,
                now,
                now,
                null,
                seeded.deviceId,
            ),
        )
    }

    @Then("{string} receives {string}")
    fun deviceReceives(
        label: String,
        event: String,
    ) {
        val socket = checkNotNull(ServerWorld.deviceSockets[label]) { "no events socket for $label" }
        socket.awaitEvent(event, 3_000)
        val device = checkNotNull(t.repos.devices.get(ServerWorld.knownDevices.getValue(label).id))
        assertEquals(DeviceStatus.REVOKED, device.status)
        val client = checkNotNull(ServerWorld.connected[label])
        assertEquals(401, client.get("/api/v1/me").status)
    }

    @Then("the profile {string} and his annotations are kept")
    fun profileKept(name: String) {
        val profile =
            t.repos.profiles
                .list()
                .singleOrNull { it.name == name }
        assertNotNull(profile, "the profile $name must still exist")
        assertEquals(Role.GUEST, profile!!.role)
        val kept = t.repos.annotations.get(marcoAnnotationId)
        assertNotNull(kept)
        assertNull(kept!!.deletedAt)
        val device =
            checkNotNull(
                t.repos.devices.get(
                    ServerWorld.knownDevices.values
                        .last()
                        .id,
                ),
            )
        assertEquals(profile.id, device.profileId, "the revoked device stays attached to the guest")
        // The admin can still list the guest with the revoked device.
        val listed = GuestWorld.admin().get("/api/v1/profiles")
        assertEquals(200, listed.status, listed.text)
        assertTrue(listed.text.contains(name), listed.text)
    }
}
