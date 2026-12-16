package app.leggio.server.steps

import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Outcome
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.str
import app.leggio.server.support.ServerWorld.t
import app.leggio.server.testing.Sha256Hasher
import app.leggio.server.testing.TestResponse
import io.cucumber.java.After
import io.cucumber.java.Before
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

/** Hooks, the shared "the answer is" check, and the steps of US-3.03 and US-3.04. */
class AccessSteps {
    @Before
    fun freshWorld() = ServerWorld.reset()

    @After
    fun closeWorld() = ServerWorld.close()

    // ---- background ----

    @Given("the server is running")
    fun theServerIsRunning() = ServerWorld.start()

    @Given("the server is running with the access code {string}")
    fun runningWithCode(code: String) {
        ServerWorld.code = code
        ServerWorld.start()
    }

    // ---- shared answer check ----

    @Then("the answer is {string}")
    fun theAnswerIs(answer: String) {
        val all = ServerWorld.responses.ifEmpty { listOf(checkNotNull(ServerWorld.last) { "no request was made" }) }
        all.forEach { checkAnswer(answer, it) }
    }

    private fun checkAnswer(
        answer: String,
        r: TestResponse,
    ) {
        when (answer) {
            "waiting for approval" -> {
                assertEquals(202, r.status, r.text)
                assertEquals("waiting_for_approval", str(r, "status"))
            }
            "wrong code" -> expectError(r, 401, "wrong_code")
            "too many attempts" -> expectError(r, 429, "too_many_attempts")
            "not found" -> expectError(r, 404, "not_found")
            "forbidden" -> expectError(r, 403, "forbidden")
            "duplicate" -> expectError(r, 409, "duplicate")
            "too large" -> expectError(r, 413, "too_large")
            "unsupported format" -> expectError(r, 415, "unsupported_format")
            "Too many devices connected (5). Try again later." -> {
                expectError(r, 503, "too_many_devices")
                assertEquals(
                    answer,
                    r
                        .json()
                        .jsonObject["error"]!!
                        .jsonObject["message"]!!
                        .jsonPrimitive.content,
                )
            }
            else -> error("unknown answer: $answer")
        }
    }

    private fun expectError(
        r: TestResponse,
        status: Int,
        code: String,
    ) {
        assertEquals(status, r.status, r.text)
        assertEquals(code, r.errorCode(), r.text)
    }

    // ---- US-3.03 ----

    @When("a new browser sends the code {string} and the name {string}")
    fun newBrowserSends(
        code: String,
        name: String,
    ) {
        val client = t.client()
        ServerWorld.lastClient = client
        ServerWorld.last = client.join(code, name = name)
    }

    @Then("the browser receives a device id and a device secret")
    fun receivesIdAndSecret() {
        val r = checkNotNull(ServerWorld.last)
        val id = str(r, "deviceId")
        val secret = str(r, "deviceSecret")
        assertFalse(id.isNullOrBlank(), r.text)
        assertFalse(secret.isNullOrBlank(), r.text)
        val device = t.repos.devices.get(id!!)
        assertNotNull(device, "no device row")
        assertEquals(DeviceStatus.PENDING, device!!.status)
        assertEquals(Sha256Hasher().sha256Hex(secret!!), device.secretHash, "only the SHA-256 of the secret may be stored")
    }

    @Then("the phone shows an approval request for {string}")
    fun phoneShowsRequest(label: String) {
        assertEquals(
            label,
            t.approvals.shown
                .single()
                .label,
        )
    }

    @When("a browser sends the code {string}")
    fun browserSendsCode(code: String) {
        val client = t.client()
        ServerWorld.lastClient = client
        ServerWorld.last = client.join(code, name = "Laptop")
    }

    @Then("no approval request is shown on the phone")
    fun noRequestShown() {
        assertTrue(t.approvals.shown.isEmpty(), "shown: ${t.approvals.shown}")
        assertTrue(t.phone.pendingRequests().isEmpty())
    }

    @Given("a browser at {word} has sent {int} wrong codes")
    fun browserSentWrongCodes(
        ip: String,
        count: Int,
    ) {
        val client = t.client(ip)
        ServerWorld.lastClient = client
        repeat(count) { i ->
            val r = client.join("000000", name = "Laptop")
            // the answer that triggers the block may already be the 429
            if (i < count - 1) assertEquals(401, r.status, r.text) else assertTrue(r.status == 401 || r.status == 429, r.text)
        }
    }

    @When("it sends the code {string}")
    fun itSendsCode(code: String) {
        ServerWorld.last = checkNotNull(ServerWorld.lastClient).join(code, name = "Laptop")
    }

    @Then("after {int} minutes the code {string} is accepted from {word}")
    fun afterMinutesAccepted(
        minutes: Int,
        code: String,
        ip: String,
    ) {
        t.clock.advanceMinutes(minutes - 1L)
        val still = t.client(ip).join(code, name = "Laptop")
        assertEquals(429, still.status, "still blocked just before the end: ${still.text}")
        t.clock.advanceMinutes(1)
        t.clock.advanceMillis(1_000)
        val ok = t.client(ip).join(code, name = "Laptop")
        assertEquals(202, ok.status, ok.text)
        assertEquals("waiting_for_approval", str(ok, "status"))
    }

    @Given("the browser {string} was approved as admin when the server ran before")
    fun browserApprovedBefore(label: String) {
        ServerWorld.approvedDevice(label)
    }

    @When("it sends the code {string} with its device id and device secret")
    fun sendsCodeWithCredentials(code: String) {
        val d = ServerWorld.knownDevices.values.last()
        val client = t.client()
        ServerWorld.lastClient = client
        ServerWorld.last = client.join(code, deviceId = d.id, deviceSecret = d.secret)
    }

    @Then("it enters as the admin without a new approval request")
    fun entersWithoutRequest() {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(200, r.status, r.text)
        assertEquals("entered", str(r, "status"))
        assertEquals(
            "owner",
            r
                .json()
                .jsonObject["me"]!!
                .jsonObject["role"]!!
                .jsonPrimitive.content,
        )
        assertTrue(t.approvals.arrived.isEmpty(), "a request was shown")
        val client = checkNotNull(ServerWorld.lastClient)
        val cookie = checkNotNull(client.lastSetCookie)
        assertTrue(Regex("leggio_session=[0-9a-f]{64}").containsMatchIn(cookie), cookie)
        assertTrue(cookie.contains("HttpOnly", ignoreCase = true), cookie)
        assertTrue(cookie.contains("SameSite=Strict", ignoreCase = true), cookie)
        assertFalse(cookie.contains("Secure", ignoreCase = true), cookie)
        assertEquals(200, client.get("/api/v1/me").status)
    }

    @When("it sends an old code with its device id and device secret")
    fun sendsOldCode() {
        val old = ServerWorld.currentCode()
        ServerWorld.restart("135790")
        assertNotEquals(old, ServerWorld.currentCode())
        sendsCodeWithCredentials(old)
    }

    @When("a browser sends the code {string} with a known device id and a wrong device secret")
    fun wrongSecret(code: String) {
        val d = ServerWorld.approvedDevice("Laptop")
        val client = t.client()
        ServerWorld.last = client.join(code, name = "Laptop", deviceId = d.id, deviceSecret = "not-the-secret")
        val row = checkNotNull(t.repos.devices.get(d.id))
        assertEquals(DeviceStatus.APPROVED, row.status, "the known device must stay untouched")
        assertEquals(1, t.approvals.shown.size)
    }

    // ---- US-3.04 ----

    @Given("a new browser {string} at {word} is waiting for approval")
    fun browserWaiting(
        label: String,
        ip: String,
    ) {
        ServerWorld.waiting = ServerWorld.newBrowserWaiting(label, ip)
    }

    @When("I approve the request as admin on the phone")
    fun approveOnPhone() = ServerWorld.approve(checkNotNull(ServerWorld.waiting))

    @Then("the browser enters as the admin")
    fun browserEntersAsAdmin() {
        val w = checkNotNull(ServerWorld.waiting)
        val poll = w.client.get("/api/v1/auth/requests/${w.requestId}")
        assertEquals(200, poll.status, poll.text)
        assertEquals("approved", str(poll, "status"))
        assertEquals(
            "owner",
            poll
                .json()
                .jsonObject["me"]!!
                .jsonObject["role"]!!
                .jsonPrimitive.content,
        )
        assertNotNull(w.client.sessionCookie)
        assertEquals(200, w.client.get("/api/v1/me").status)
    }

    @Then("the device {string} belongs to the profile {string}")
    fun deviceBelongsTo(
        label: String,
        profile: String,
    ) {
        val w = checkNotNull(ServerWorld.waiting)
        val row = checkNotNull(t.repos.devices.get(w.deviceId))
        assertEquals(label, row.label)
        assertEquals(profile, row.profileId)
        assertEquals(DeviceStatus.APPROVED, row.status)
        assertNotNull(row.approvedAt)
    }

    @When("I reject the request on the phone")
    fun rejectOnPhone() {
        val outcome = t.phone.reject(checkNotNull(ServerWorld.waiting).requestId)
        assertTrue(outcome is Outcome.Ok, "$outcome")
    }

    @When("{int} minutes pass without an answer")
    fun minutesPass(minutes: Int) {
        t.clock.advanceMinutes(minutes.toLong())
        t.clock.advanceMillis(1_000)
    }

    @Then("the browser sees {string}")
    fun browserSees(message: String) {
        val w = checkNotNull(ServerWorld.waiting)
        val poll = w.client.get("/api/v1/auth/requests/${w.requestId}")
        assertEquals(200, poll.status, poll.text)
        val expected = if (message == "Your request was rejected") "rejected" else "expired"
        assertEquals(expected, str(poll, "status"), poll.text)
        assertEquals(message, str(poll, "message"))
    }

    @Then("the browser has no session")
    fun browserHasNoSession() {
        val w = checkNotNull(ServerWorld.waiting)
        assertNull(w.client.sessionCookie)
        assertEquals(401, w.client.get("/api/v1/me").status)
        assertTrue(
            t.repos.sessions
                .list()
                .none { it.deviceId == w.deviceId },
        )
    }

    @Then("the request disappears from the phone")
    fun requestDisappears() {
        assertTrue(t.approvals.shown.isEmpty(), "shown: ${t.approvals.shown}")
        assertTrue(t.phone.pendingRequests().isEmpty())
    }

    @Given("a browser is connected as the admin")
    fun adminConnected() {
        ServerWorld.admin = ServerWorld.enterAsAdmin("Admin browser")
    }

    @When("it tries to approve the waiting request through the API")
    fun triesToApprove() {
        val admin = ServerWorld.adminClient()
        val w = checkNotNull(ServerWorld.waiting)
        ServerWorld.responses =
            listOf(
                admin.postJson("/api/v1/devices/${w.deviceId}/approve"),
                admin.postJson("/api/v1/requests/${w.requestId}/approve"),
                admin.postJson("/api/v1/auth/requests/${w.requestId}/approve"),
            )
    }
}
