package app.leggio.core.testing

import app.leggio.core.model.Message
import app.leggio.core.model.NetworkKind
import app.leggio.core.model.Outcome
import app.leggio.core.model.ServerAddress
import app.leggio.core.model.ServerStatus
import app.leggio.core.port.ServerController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A [ServerController] for UI tests: nothing is started, the screen sees what the test sets.
 * `start()` answers with [nextStartResult] (default: success with the current [status] marked running).
 */
class FakeServerController(
    initial: ServerStatus = ServerStatus.STOPPED,
) : ServerController {
    private val state = MutableStateFlow(initial)
    override val status: StateFlow<ServerStatus> = state

    var startCalls = 0
        private set
    var stopCalls = 0
        private set

    /** What the next `start()` returns; null = succeed with [wifiRunning]. */
    var nextStartResult: Outcome<ServerStatus>? = null

    fun setStatus(status: ServerStatus) {
        state.value = status
    }

    override suspend fun start(): Outcome<ServerStatus> {
        startCalls++
        val result = nextStartResult ?: Outcome.Ok(wifiRunning())
        if (result is Outcome.Ok) state.value = result.value
        return result
    }

    override suspend fun stop() {
        stopCalls++
        state.value = ServerStatus.STOPPED
    }

    companion object {
        fun wifiRunning(
            code: String = "481902",
            startedAt: Long = 0L,
        ) = ServerStatus(
            running = true,
            port = 8080,
            addresses = listOf(ServerAddress("http://192.168.1.23:8080", NetworkKind.WIFI)),
            accessCode = code,
            startedAt = startedAt,
        )

        fun portBusy(port: Int = 8080) = Outcome.Failed(Message("server.port_busy", mapOf("port" to port.toString())))

        fun noNetwork() = Outcome.Failed(Message("server.no_network"))
    }
}
