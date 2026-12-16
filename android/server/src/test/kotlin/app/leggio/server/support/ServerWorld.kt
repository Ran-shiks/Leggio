package app.leggio.server.support

import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Outcome
import app.leggio.core.model.ServerSettings
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.server.testing.Sha256Hasher
import app.leggio.server.testing.TestClient
import app.leggio.server.testing.TestEventSocket
import app.leggio.server.testing.TestResponse
import app.leggio.server.testing.TestServer
import app.leggio.server.testing.TestServerFactory
import app.leggio.server.testing.TestServerOptions
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue

/** A browser that asked to enter and waits for the phone. */
class Waiting(
    val client: TestClient,
    val label: String,
    val requestId: String,
    val deviceId: String,
    val deviceSecret: String,
)

/** A device row that exists in storage as if approved in an earlier run. */
class KnownDevice(
    val id: String,
    val label: String,
    val secret: String,
)

/** Everything one scenario shares. Reset before each scenario, closed after it. */
object ServerWorld {
    /** Stories talk about 300 MB limits: bodies and limits are 1/UPLOAD_SCALE of the story's numbers (T3-questions Q6). */
    const val UPLOAD_SCALE = 100

    var code = "481902"
    var settings = ServerSettings()
    var uploadLimitMb = settings.maxUploadMb

    private var server: TestServer? = null
    val t: TestServer get() = checkNotNull(server) { "the server was never started in this scenario" }

    val knownDevices = linkedMapOf<String, KnownDevice>()
    val connected = linkedMapOf<String, TestClient>()
    val deviceSockets = linkedMapOf<String, TestEventSocket>()
    val sockets = mutableListOf<TestEventSocket>()

    var last: TestResponse? = null
        set(value) {
            field = value
            responses = emptyList()
        }
    var responses: List<TestResponse> = emptyList()
    var waiting: Waiting? = null
    var admin: TestClient? = null
    var ipCounter = 100
    var lastClient: TestClient? = null
    var stoppedPort: Int? = null
    var uploadBody: ByteArray = ByteArray(0)
    var existingBookId: String? = null
    var annotationId: String? = null

    fun reset() {
        close()
        code = "481902"
        settings = ServerSettings()
        uploadLimitMb = settings.maxUploadMb
        server = null
        knownDevices.clear()
        connected.clear()
        deviceSockets.clear()
        sockets.clear()
        last = null
        responses = emptyList()
        waiting = null
        admin = null
        ipCounter = 100
        lastClient = null
        stoppedPort = null
        uploadBody = ByteArray(0)
        existingBookId = null
        annotationId = null
    }

    fun close() {
        sockets.forEach { runCatching { it.close() } }
        deviceSockets.values.forEach { runCatching { it.close() } }
        runCatching { server?.close() }
    }

    fun start() {
        val created = TestServerFactory.create(TestServerOptions(code = code, settings = settings))
        server = created
        created.start()
    }

    /** Stop (as the phone's button does) and start again with [newCode]. The browser sessions are gone. */
    fun restart(newCode: String) {
        t.random.queueCode(newCode)
        t.stopFromPhone()
        t.close()
        t.start()
    }

    fun nextIp(): String = "192.168.1.${ipCounter++}"

    fun body(r: TestResponse): JsonObject = r.json().jsonObject

    fun str(
        r: TestResponse,
        field: String,
    ): String? = body(r)[field]?.jsonPrimitive?.content

    fun currentCode(): String = checkNotNull(t.accessCode) { "the server has no access code" }

    // ---- known devices ----

    /** Inserts an approved device as an earlier run would have left it. */
    fun approvedDevice(label: String): KnownDevice {
        val id = "dev-" + label.lowercase().replace(Regex("[^a-z0-9]+"), "-")
        val secret = "secret-of-$id"
        val now = t.clock.now()
        t.repos.devices.insert(
            Device(id, OWNER_PROFILE_ID, label, Sha256Hasher().sha256Hex(secret), DeviceStatus.APPROVED, null, now, now, null),
        )
        return KnownDevice(id, label, secret).also { knownDevices[label] = it }
    }

    /** The device enters with the current code, device id and secret: 200 and a cookie. */
    fun connect(
        device: KnownDevice,
        withSocket: Boolean = false,
    ): TestClient {
        val client = t.client(nextIp())
        val r = client.join(currentCode(), deviceId = device.id, deviceSecret = device.secret)
        assertEquals(200, r.status, "join of ${device.label}: ${r.text}")
        assertNotNull(client.sessionCookie, "no session cookie for ${device.label}")
        connected[device.label] = client
        if (withSocket) deviceSockets[device.label] = client.events()
        return client
    }

    // ---- a new browser that the admin approves on the phone ----

    fun newBrowserWaiting(
        label: String,
        ip: String,
    ): Waiting {
        val client = t.client(ip)
        val r = client.join(currentCode(), name = label)
        assertEquals(202, r.status, "join: ${r.text}")
        val w = Waiting(client, label, str(r, "requestId")!!, str(r, "deviceId")!!, str(r, "deviceSecret")!!)
        return w
    }

    fun approve(w: Waiting) {
        val outcome = t.phone.approveAsAdmin(w.requestId)
        assertTrue(outcome is Outcome.Ok, "approve failed: $outcome")
    }

    /** A new browser enters through the full flow: right code, approval on the phone, poll. */
    fun enterAsAdmin(label: String = "Browser"): TestClient {
        val w = newBrowserWaiting("$label $ipCounter", nextIp())
        approve(w)
        val poll = w.client.get("/api/v1/auth/requests/${w.requestId}")
        assertEquals(200, poll.status, poll.text)
        assertEquals("approved", str(poll, "status"), poll.text)
        assertNotNull(w.client.sessionCookie, "no session cookie after approval")
        return w.client
    }

    fun adminClient(): TestClient = checkNotNull(admin) { "no browser is connected as the admin" }
}
