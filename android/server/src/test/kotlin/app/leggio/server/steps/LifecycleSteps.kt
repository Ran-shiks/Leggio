package app.leggio.server.steps

import app.leggio.core.service.ServerAddressService
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.IOException

/** US-3.01: codes, stopping, port. */
class LifecycleSteps {
    @Given("the server was started with the code {string}")
    fun startedWithCode(code: String) {
        ServerWorld.code = code.filter { it.isDigit() }
        ServerWorld.start()
        assertEquals(ServerWorld.code, t.accessCode)
    }

    @When("I stop and start the server again")
    fun stopAndStartAgain() {
        ServerWorld.restart("135790")
    }

    @Then("the access code is a new 6-digit code")
    fun newSixDigitCode() {
        val code = checkNotNull(t.accessCode)
        assertTrue(Regex("\\d{6}").matches(code), code)
        assertNotEquals(ServerWorld.code, code)
    }

    @Then("the code {string} is no longer accepted")
    fun oldCodeRefused(old: String) {
        val r = t.client().join(old.filter { it.isDigit() }, name = "Laptop")
        assertEquals(401, r.status, r.text)
        assertEquals("wrong_code", r.errorCode())
        assertEquals(0, t.approvals.shown.size)
    }

    @When("I tap {string} in the notification")
    fun tapInNotification(button: String) {
        assertEquals("Stop", button)
        ServerWorld.sockets += ServerWorld.adminClient().events()
        ServerWorld.stoppedPort = t.port
        t.stopFromPhone()
    }

    @Then("the browser receives the event {string} with reason {string}")
    fun receivesStopping(
        name: String,
        reason: String,
    ) {
        val frame = ServerWorld.sockets.last().awaitEvent(name, 3_000)
        assertEquals(
            reason,
            frame.payload.jsonObject["reason"]!!
                .jsonPrimitive.content,
        )
        assertTrue(frame.payload.jsonObject.containsKey("inSeconds"))
    }

    @Then("the server no longer answers on its address")
    fun noLongerAnswers() {
        val port = checkNotNull(ServerWorld.stoppedPort)
        val failure = runCatching { ServerWorld.adminClient().get("/api/v1/me") }.exceptionOrNull()
        assertTrue(failure is IOException, "port $port still answered or failed oddly: $failure")
    }

    @Then("the browser's session is no longer valid")
    fun sessionNoLongerValid() {
        val admin = ServerWorld.adminClient()
        val token = checkNotNull(admin.sessionCookie)
        assertNull(t.deps.access.session(token), "the session survived the stop")
        // a new run: the old cookie must not work there either
        ServerWorld.restart("246813")
        val again = t.client(admin.remoteAddress)
        again.sessionCookie = token
        val r = again.get("/api/v1/me")
        assertEquals(401, r.status, r.text)
        assertEquals("unauthorized", r.errorCode())
    }

    @Given("the setting {string} is {int}")
    fun settingIs(
        key: String,
        value: Int,
    ) {
        when (key) {
            "server.port" -> ServerWorld.settings = ServerWorld.settings.copy(port = value)
            "server.max_upload_mb" -> ServerWorld.uploadLimitMb = value
            "server.idle_timeout_min" -> {
                ServerWorld.settings = ServerWorld.settings.copy(idleTimeoutMin = value)
                // T5: the timeout is read at every idle check, so a running server follows the setting at once.
                runCatching { t }.getOrNull()?.let {
                    it.repos.serverSettings.put(
                        it.repos.serverSettings
                            .get()
                            .copy(idleTimeoutMin = value),
                    )
                }
            }
            else -> error("unknown setting $key")
        }
    }

    @When("I start the server")
    fun iStartTheServer() = ServerWorld.start()

    @Then("the address ends with {string}")
    fun addressEndsWith(suffix: String) {
        val port =
            t.deps.serverSettings
                .get()
                .port
        val addresses = ServerAddressService().addresses(t.network.current(), port)
        assertTrue(addresses.isNotEmpty(), "no address")
        addresses.forEach { assertTrue(it.url.endsWith(suffix), it.url) }
    }
}
