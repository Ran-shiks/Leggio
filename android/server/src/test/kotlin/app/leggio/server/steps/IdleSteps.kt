package app.leggio.server.steps

import app.leggio.core.model.StopReason
import app.leggio.core.service.IDLE_WARNING_SECONDS
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import app.leggio.server.testing.TestEventSocket
import app.leggio.server.testing.advanceIdleMinutes
import app.leggio.server.testing.advanceIdleSeconds
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

/** US-5.03: the server turns itself off when nobody uses it. Time moves only through the fake clock. */
class IdleSteps {
    private var socket: TestEventSocket? = null
    private var bookId: String = ""

    @Given("the server is running with an idle timeout of {int} minutes")
    fun runningWithIdleTimeout(minutes: Int) {
        ServerWorld.settings = ServerWorld.settings.copy(idleTimeoutMin = minutes)
        ServerWorld.start()
    }

    /** A browser connected before the quiet time starts, so "connected browsers" has someone to tell. */
    private fun connectBrowser(): TestEventSocket {
        val admin = ServerWorld.enterAsAdmin("Reader")
        ServerWorld.admin = admin
        return admin.events().also { socket = it }
    }

    @When("{int} minutes pass without activity")
    fun minutesPassWithoutActivity(minutes: Int) {
        if (socket == null) connectBrowser()
        t.advanceIdleMinutes(minutes.toLong())
    }

    @Then("the notification shows {string}")
    fun notificationShows(text: String) {
        assertEquals("The server will stop in 2 minutes", text)
        assertEquals(IDLE_WARNING_SECONDS, t.idleNotices.current, "warnings so far: ${t.idleNotices.warnings}")
        assertEquals(listOf(IDLE_WARNING_SECONDS), t.idleNotices.warnings, "the warning is given once")
    }

    @Then("connected browsers receive {string} with {int} seconds and reason {string}")
    fun browsersReceive(
        name: String,
        seconds: Int,
        reason: String,
    ) {
        val open = checkNotNull(socket) { "no browser was connected" }
        val frame = open.awaitEvent(name, 3_000)
        assertEquals(
            seconds,
            frame.payload.jsonObject["inSeconds"]!!
                .jsonPrimitive.content
                .toInt(),
        )
        assertEquals(
            reason,
            frame.payload.jsonObject["reason"]!!
                .jsonPrimitive.content,
        )
        // still within the warning period: another check must not repeat it
        t.advanceIdleSeconds(30)
        Thread.sleep(200)
        assertEquals(1, open.frames.count { it.name == name }, "the warning is sent once: ${open.frames.map { it.name }}")
        assertTrue(t.server.isRunning, "the server must still run during the warning")
    }

    @Then("the server stops")
    fun serverStops() {
        assertFalse(t.server.isRunning, "the server is still running")
        assertEquals(listOf(StopReason.IDLE), t.stopRequests)
    }

    @Given("a browser has {string} open and sends a heartbeat every 30 seconds")
    fun browserWithBookOpen(title: String) {
        assertEquals("Dracula", title)
        bookId = t.phone.importFixture("dracula.epub").id
        connectBrowser()
    }

    @When("{int} minutes pass without any other request")
    fun minutesPassWithHeartbeats(minutes: Int) {
        val open = checkNotNull(socket)
        repeat(minutes * 2) {
            open.heartbeat(bookId)
            Thread.sleep(15)
            t.advanceIdleSeconds(30)
        }
    }

    @Then("the server is still running")
    fun serverStillRunning() {
        assertTrue(t.server.isRunning, "the server stopped: ${t.stopRequests}")
        assertTrue(t.stopRequests.isEmpty(), "stop requests: ${t.stopRequests}")
        assertEquals(null, t.idleNotices.current, "no warning may be showing")
    }
}
