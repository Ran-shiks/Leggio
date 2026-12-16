package app.leggio.hosting

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.model.ServerStatus
import app.leggio.core.model.StopReason
import app.leggio.core.port.Clock
import app.leggio.core.port.NetworkAddressProvider
import app.leggio.core.port.ServerController
import app.leggio.core.service.AccessService
import app.leggio.core.service.ServerAddressService
import app.leggio.core.service.ServerSettingsService
import app.leggio.server.LeggioServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.BindException

/**
 * Production [ServerController]: binds the Ktor server, makes the access code and keeps the process alive with
 * [ServerService] (foreground notification, Wi-Fi and wake locks) for as long as the server runs.
 * [buildServer] makes the server for a port; `onStopRequested` of its deps must call [finishStop].
 */
class AndroidServerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val network: NetworkAddressProvider,
    private val addresses: ServerAddressService,
    private val settings: ServerSettingsService,
    private val access: AccessService,
    private val clock: Clock,
    private val buildServer: (port: Int) -> LeggioServer,
) : ServerController {
    private val state = MutableStateFlow(ServerStatus.STOPPED)
    override val status: StateFlow<ServerStatus> = state
    private val lock = Mutex()
    private var server: LeggioServer? = null
    private var watcher: Job? = null

    override suspend fun start(): Outcome<ServerStatus> = lock.withLock { startLocked(startService = true) }

    /**
     * Restarts the Ktor engine inside the already-running foreground service (new access code, no sessions).
     * The service is never stopped and started again: that would be a foreground-service start from the background,
     * which Android 12+ refuses.
     */
    suspend fun restart(): Outcome<ServerStatus> =
        lock.withLock {
            val running = server ?: return Outcome.Ok(state.value)
            server = null
            watcher?.cancel()
            withContext(Dispatchers.IO) {
                runCatching { running.stop(StopReason.STOP) }
                runCatching { running.stopNow() }
            }
            state.value = ServerStatus.STOPPED
            val result = startLocked(startService = false)
            if (result is Outcome.Failed) context.stopService(Intent(context, ServerService::class.java))
            result
        }

    private suspend fun startLocked(startService: Boolean): Outcome<ServerStatus> {
        run {
            if (state.value.running) return Outcome.Ok(state.value)
            val networks = network.current()
            if (networks.isEmpty()) return Outcome.Failed(Message("server.no_network"))
            val port = withContext(Dispatchers.IO) { settings.get().port }
            val started =
                try {
                    withContext(Dispatchers.IO) { buildServer(port).start() }
                } catch (e: Exception) {
                    return Outcome.Failed(failureOf(e, port))
                }
            val code = withContext(Dispatchers.IO) { access.startServer() }
            server = started
            val running =
                ServerStatus(true, started.boundPort, addresses.addresses(networks, started.boundPort), code, clock.now())
            if (startService) {
                try {
                    ContextCompat.startForegroundService(context, Intent(context, ServerService::class.java))
                } catch (e: Exception) {
                    withContext(Dispatchers.IO) {
                        runCatching { started.stopNow() }
                        runCatching { access.stopServer() }
                    }
                    server = null
                    return Outcome.Failed(Message("server.start_failed"))
                }
            }
            state.value = running
            watcher = scope.launch { network.changes().collect { updateAddresses(it) } }
            return Outcome.Ok(running)
        }
    }

    private fun updateAddresses(networks: List<app.leggio.core.model.NetworkAddress>) {
        state.update { s -> if (s.running) s.copy(addresses = addresses.addresses(networks, s.port)) else s }
    }

    override suspend fun stop() {
        val running = server ?: return
        withContext(Dispatchers.IO) { runCatching { running.stop(StopReason.STOP) } }
        finishStop()
    }

    /** Closes everything after the server announced `server.stopping` (also called when a browser asks to stop). */
    suspend fun finishStop(): Unit =
        lock.withLock {
            val running = server ?: return
            server = null
            watcher?.cancel()
            withContext(Dispatchers.IO) {
                running.stopNow()
                runCatching { access.stopServer() }
            }
            state.value = ServerStatus.STOPPED
            context.stopService(Intent(context, ServerService::class.java))
        }

    private fun failureOf(
        e: Exception,
        port: Int,
    ): Message {
        val busy = generateSequence<Throwable>(e) { it.cause }.any { it is BindException || it.message?.contains("in use") == true }
        return if (busy) Message("server.port_busy", mapOf("port" to port.toString())) else Message("server.start_failed")
    }
}
