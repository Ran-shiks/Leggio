package app.leggio.server.steps

import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Outcome
import app.leggio.core.model.Role
import app.leggio.server.support.GuestWorld
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.str
import app.leggio.server.support.ServerWorld.t
import app.leggio.server.support.Waiting
import app.leggio.server.testing.TestClient
import app.leggio.server.testing.seedGuest
import io.cucumber.java.After
import io.cucumber.java.Before
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue

/** US-4.01: letting someone in as a guest. Also the T4 hooks. */
class GuestAccessSteps {
    private var marco: Waiting? = null
    private var second: Waiting? = null
    private var marcoDeviceSecret: String = ""

    @Before
    fun freshGuestWorld() = GuestWorld.reset()

    /** The backgrounds of US-4.02 to 4.07 never say "the server is running": it starts here, after the T3 reset hook. */
    @Before(value = "@T4 and @server and not @US-4.01", order = 20_000)
    fun startServerForGuests() = ServerWorld.start()

    @After
    fun closeGuestWorld() = GuestWorld.close()

    private fun waiting(name: String): Waiting = ServerWorld.newBrowserWaiting(name, ServerWorld.nextIp())

    private fun meOf(
        w: Waiting,
        poll: app.leggio.server.testing.TestResponse,
    ) = poll.json().jsonObject["me"]!!.jsonObject

    /** Polls the request; the browser must be in. Returns the answer. */
    private fun poll(w: Waiting) = w.client.get("/api/v1/auth/requests/${w.requestId}")

    @Given("a new browser sent the current code with the name {string}")
    fun newBrowserSent(name: String) {
        val w = waiting(name)
        marco = w
        ServerWorld.waiting = w
    }

    @When("I approve the request as guest")
    fun approveAsGuest() {
        val w = checkNotNull(marco)
        val outcome = t.phone.approveAsGuest(w.requestId)
        assertTrue(outcome is Outcome.Ok, "approve as guest failed: $outcome")
    }

    @Then("there is a profile {string} with role {string}")
    fun profileWithRole(
        name: String,
        role: String,
    ) {
        assertEquals("guest", role)
        val profile =
            t.repos.profiles
                .list()
                .single { it.name == name }
        assertEquals(Role.GUEST, profile.role)
        val w = checkNotNull(marco)
        val device = checkNotNull(t.repos.devices.get(w.deviceId))
        assertEquals(profile.id, device.profileId, "the device must belong to the new guest profile")
        assertEquals(DeviceStatus.APPROVED, device.status)
    }

    @Then("the browser enters as {string}")
    fun browserEntersAs(name: String) {
        val w = checkNotNull(marco)
        val poll = poll(w)
        assertEquals(200, poll.status, poll.text)
        assertEquals("approved", str(poll, "status"), poll.text)
        val me = meOf(w, poll)
        assertEquals(name, me["profile"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("guest", me["role"]!!.jsonPrimitive.content)
        assertNotNull(w.client.sessionCookie, "no session cookie")
        val live = w.client.get("/api/v1/me")
        assertEquals(200, live.status, live.text)
        assertEquals("guest", str(live, "role"))
        assertEquals(
            name,
            live
                .json()
                .jsonObject["profile"]!!
                .jsonObject["name"]!!
                .jsonPrimitive.content,
        )
    }

    @Then("{string} cannot download and cannot upload")
    fun cannotDownloadNorUpload(name: String) {
        val w = checkNotNull(marco)
        val me =
            w.client
                .get("/api/v1/me")
                .json()
                .jsonObject["permissions"]!!
                .jsonObject
        assertEquals("false", me["canDownload"]!!.jsonPrimitive.content)
        assertEquals("false", me["canUpload"]!!.jsonPrimitive.content)
        val profile =
            t.repos.profiles
                .list()
                .single { it.name == name }
        assertFalse(profile.canDownload)
        assertFalse(profile.canUpload)
    }

    // ---- a guest comes back with the code only ----

    @Given("{string} was approved as guest and read {string} up to {int}%")
    fun approvedAndRead(
        name: String,
        title: String,
        percent: Int,
    ) {
        val w = checkNotNull(marco)
        assertEquals(name, w.label)
        approveAsGuest()
        assertEquals(200, poll(w).status)
        marcoDeviceSecret = w.deviceSecret
        // The guest can only read what is shared with him.
        GuestWorld.putOnShelf(title, "Novels")
        GuestWorld.share(name, "Novels")
        val saved =
            w.client.putJson(
                "/api/v1/books/${GuestWorld.bookId(title)}/state",
                """{"locator":${GuestWorld.locator(percent / 100.0)},"progression":${percent / 100.0}}""",
            )
        assertEquals(200, saved.status, saved.text)
    }

    @When("the server is started again and {string} sends the new code with his device id and device secret")
    fun restartAndComeBack(name: String) {
        val w = checkNotNull(marco)
        assertEquals(name, w.label)
        val before = ServerWorld.currentCode()
        ServerWorld.restart("135790")
        assertTrue(ServerWorld.currentCode() != before, "the code must change at a restart")
        val client = t.client(ServerWorld.nextIp())
        ServerWorld.lastClient = client
        ServerWorld.last = client.join(ServerWorld.currentCode(), deviceId = w.deviceId, deviceSecret = marcoDeviceSecret)
    }

    @Then("he enters as {string} without a new approval request")
    fun entersWithoutRequest(name: String) {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(200, r.status, r.text)
        assertEquals("entered", str(r, "status"))
        val me = r.json().jsonObject["me"]!!.jsonObject
        assertEquals(name, me["profile"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("guest", me["role"]!!.jsonPrimitive.content)
        assertTrue(t.approvals.shown.isEmpty(), "no approval request may be shown: ${t.approvals.shown}")
        assertTrue(t.phone.pendingRequests().isEmpty())
        GuestWorld.clients[name] = checkNotNull(ServerWorld.lastClient)
    }

    @Then("{string} opens at {int}% for him")
    fun opensAtForHim(
        title: String,
        percent: Int,
    ) {
        val client: TestClient = checkNotNull(ServerWorld.lastClient)
        val r = client.get("/api/v1/books/${GuestWorld.bookId(title)}/state")
        assertEquals(200, r.status, r.text)
        assertEquals(
            percent / 100.0,
            r
                .json()
                .jsonObject["progression"]!!
                .jsonPrimitive.content
                .toDouble(),
            0.0001,
        )
    }

    // ---- two guests with the same name ----

    @Given("a guest profile {string} already exists")
    fun guestAlreadyExists(name: String) {
        t.seedGuest(name)
    }

    @When("I approve a different new browser named {string} as guest")
    fun approveDifferentBrowser(name: String) {
        val w = waiting(name)
        second = w
        val outcome = t.phone.approveAsGuest(w.requestId)
        assertTrue(outcome is Outcome.Ok, "approve as guest failed: $outcome")
        assertEquals(200, poll(w).status)
    }

    @Then("there are two guest profiles, shown as {string} and {string}")
    fun twoGuestProfiles(
        first: String,
        secondName: String,
    ) {
        checkNotNull(second)
        val stored =
            t.repos.profiles
                .list()
                .filter { it.role == Role.GUEST }
                .map { it.name }
        assertEquals(setOf(first, secondName), stored.toSet(), "stored guest names: $stored")
        assertEquals(2, stored.size)
        val listed = GuestWorld.admin().get("/api/v1/profiles")
        assertEquals(200, listed.status, listed.text)
        val shown = GuestWorld.array(listed).map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(listOf(first, secondName), shown.sortedBy { it.length }, "shown: $shown")
    }
}
