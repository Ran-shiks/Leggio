package app.leggio.server.steps

import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Outcome
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

/** US-3.05 (revoke) and US-3.12 (device limit). */
class DeviceSteps {
    private var sixth: app.leggio.server.support.KnownDevice? = null

    private fun device(label: String) = checkNotNull(ServerWorld.knownDevices[label]) { "no device $label" }

    @Given("the devices {string} and {string} are approved as admin")
    fun devicesApproved(
        a: String,
        b: String,
    ) {
        ServerWorld.approvedDevice(a)
        ServerWorld.approvedDevice(b)
    }

    @Given("{string} is connected")
    fun deviceConnected(label: String) {
        ServerWorld.connect(device(label), withSocket = true)
    }

    @When("I revoke {string}")
    fun revoke(label: String) {
        val outcome = t.deps.devices.revoke(device(label).id)
        assertTrue(outcome is Outcome.Ok, "$outcome")
    }

    @Then("{string} receives the event {string}")
    fun receivesEvent(
        label: String,
        name: String,
    ) {
        val socket = checkNotNull(ServerWorld.deviceSockets[label]) { "$label has no open events socket" }
        socket.awaitEvent(name, 3_000)
        assertEquals(
            DeviceStatus.REVOKED,
            t.repos.devices
                .get(device(label).id)!!
                .status,
        )
    }

    @Then("its next request is refused")
    fun nextRequestRefused() {
        val client = ServerWorld.connected.values.last()
        val r = client.get("/api/v1/me")
        assertEquals(401, r.status, r.text)
        assertEquals("unauthorized", r.errorCode())
    }

    @Given("{string} was revoked")
    fun wasRevoked(label: String) {
        revoke(label)
    }

    @When("{string} sends the current code with its device id and device secret")
    fun sendsCurrentCode(label: String) {
        val d = device(label)
        ServerWorld.last = t.client(ServerWorld.nextIp()).join(ServerWorld.currentCode(), deviceId = d.id, deviceSecret = d.secret)
        assertEquals(1, t.approvals.shown.size, "the phone must show a new approval request")
    }

    // ---- US-3.12 ----

    @Given("the server is running with the device limit {int}")
    fun runningWithLimit(limit: Int) {
        ServerWorld.settings = ServerWorld.settings.copy(maxClients = limit)
        ServerWorld.start()
    }

    @Given("{int} devices are connected")
    fun devicesConnected(count: Int) {
        (1..count).forEach { ServerWorld.connect(ServerWorld.approvedDevice("Device $it")) }
        assertEquals(count, t.deps.access.connectedCount())
    }

    @When("a sixth approved device sends the current code")
    fun sixthSends() {
        val d = ServerWorld.approvedDevice("Device 6")
        sixth = d
        ServerWorld.last = t.client(ServerWorld.nextIp()).join(ServerWorld.currentCode(), deviceId = d.id, deviceSecret = d.secret)
    }

    @When("one of them logs out")
    fun oneLogsOut() {
        val client = ServerWorld.connected.values.first()
        val r = client.postJson("/api/v1/auth/logout")
        assertTrue(r.status in 200..204, "${r.status} ${r.text}")
        assertNull(client.sessionCookie, "the cookie must be cleared")
        assertEquals(401, client.get("/api/v1/me").status)
        val d = ServerWorld.approvedDevice("Device 6")
        sixth = d
    }

    @Then("a sixth approved device can enter")
    fun sixthCanEnter() {
        val d = checkNotNull(sixth)
        val r = t.client(ServerWorld.nextIp()).join(ServerWorld.currentCode(), deviceId = d.id, deviceSecret = d.secret)
        assertEquals(200, r.status, r.text)
        assertEquals("entered", ServerWorld.str(r, "status"))
    }
}
