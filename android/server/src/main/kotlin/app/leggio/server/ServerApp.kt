package app.leggio.server

import app.leggio.core.MessageCatalog
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.StopReason
import app.leggio.core.port.BookFileStore
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.DomainEventBus
import app.leggio.core.port.ShelfRepository
import app.leggio.core.service.AccessService
import app.leggio.core.service.AnnotationService
import app.leggio.core.service.BackupService
import app.leggio.core.service.BookDeleter
import app.leggio.core.service.BookEditor
import app.leggio.core.service.BookVisibility
import app.leggio.core.service.ColorLabelService
import app.leggio.core.service.DeviceService
import app.leggio.core.service.GuestService
import app.leggio.core.service.IdleShutdownService
import app.leggio.core.service.IdleState
import app.leggio.core.service.LibraryService
import app.leggio.core.service.MarkdownExporter
import app.leggio.core.service.OverlayService
import app.leggio.core.service.ReaderSettingsService
import app.leggio.core.service.ReadingService
import app.leggio.core.service.ServerSettingsService
import app.leggio.core.service.ShelfService
import app.leggio.core.service.SyncService
import app.leggio.core.service.UploadService
import app.leggio.server.api.ApiPaths
import app.leggio.server.routes.DemoBackend
import app.leggio.server.routes.EventHub
import app.leggio.server.routes.installBodyLimits
import app.leggio.server.routes.listRoutes
import app.leggio.server.routes.mountRoutes
import app.leggio.server.routes.respondFailure
import app.leggio.server.security.RegisteredRoute
import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.CallFailed
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.partialcontent.PartialContent
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.File

/** Everything the server needs from the phone's domain. In the app these are the real services; tests build them over fakes. */
class ServerDeps(
    val clock: Clock,
    val messages: MessageCatalog,
    val books: BookRepository,
    val shelfRepository: ShelfRepository,
    val files: BookFileStore,
    val bus: DomainEventBus,
    val access: AccessService,
    val devices: DeviceService,
    val serverSettings: ServerSettingsService,
    val library: LibraryService,
    val shelves: ShelfService,
    val editor: BookEditor,
    val deleter: BookDeleter,
    val upload: UploadService,
    val colorLabels: ColorLabelService,
    val exporter: MarkdownExporter,
    val readerSettings: ReaderSettingsService,
    /** Services are bound to a profile and a device: the server asks for the ones of the logged-in browser. */
    val readingFor: (profileId: String, deviceId: String) -> ReadingService,
    val annotationsFor: (profileId: String, deviceId: String) -> AnnotationService,
    /** T4: guest profiles, shelf sharing, permissions, role changes. */
    val guests: GuestService,
    /** T4: "Show notes of ..." (owner overlays). */
    val overlays: OverlayService,
    /** T4: what each profile may see; the filter behind every library, book, file and event response. */
    val visibility: BookVisibility,
    /** T5: applies the offline queue (`POST /sync`) and measures browser clock offsets from heartbeats. */
    val sync: SyncService,
    /** T5: `GET /backup`, `POST /backup/restore`. */
    val backup: BackupService,
    /** T5: idle countdown. Every request and heartbeat calls `idle.touch()`; [LeggioServer.checkIdleNow] drives it. */
    val idle: IdleShutdownService,
    /** Called by `POST /server/stop` after `server.stopping` was sent; the app stops the foreground service. */
    val onStopRequested: (StopReason) -> Unit = {},
    /** T5: called after a successful restore, after `server.stopping` was sent; the app restarts the server (new code, no sessions). */
    val onRestored: () -> Unit = {},
)

/** Server options. `remoteAddress` is how the IP of a request is found; only the test factory overrides it. */
class ServerConfig(
    val host: String = "0.0.0.0",
    /** 0 picks a free port (tests). */
    val port: Int = 8080,
    val demo: Boolean = false,
    /** Folder holding `library/dist` (served at `/`) and `reader/dist` (served at `/reader/`); null serves no web files. */
    val webRoot: File? = null,
    val remoteAddress: (ApplicationCall) -> String = { it.request.origin.remoteHost },
    /** Seconds between `server.stopping` and the real shutdown. */
    val stopGraceSeconds: Int = 2,
    /** Demo server only: what the `/__demo` routes act on. Looked up at request time (it is built after the server). */
    val demoBackend: () -> DemoBackend? = { null },
)

private const val PING_MS = 20_000L
private const val TIMEOUT_MS = 40_000L

/** JSON settings shared by routes and the WebSocket. */
val ServerJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = true
        encodeDefaults = true
    }

/** What every route group needs. */
class ServerContext(
    val deps: ServerDeps,
    val config: ServerConfig,
    val lifecycle: ServerLifecycle,
) {
    /** Fan-out of domain events to the open WebSockets; starts listening at once. */
    val hub: EventHub = EventHub(deps.bus)

    /** Open event sockets, so the demo "unreachable" switch can close them. */
    val sockets: MutableSet<DefaultWebSocketServerSession> =
        java.util.concurrent.ConcurrentHashMap
            .newKeySet()

    /** T5: opIds of every `POST /sync` request, in order (the demo route `/__demo/sync-requests` shows it). */
    val syncLog = SyncRequestLog()

    /**
     * T5, demo only: true while `/__demo/connectivity` made the phone "unreachable". While true, every `/api/v1`
     * request is answered 503 `unavailable` with header `X-Leggio-Unreachable: 1` and event sockets are closed.
     */
    @Volatile
    var unreachable: Boolean = false
}

/** Thread-safe list of the opIds of each sync request. */
class SyncRequestLog {
    private val batches = java.util.concurrent.CopyOnWriteArrayList<List<String>>()

    fun add(opIds: List<String>) {
        batches += opIds
    }

    fun all(): List<List<String>> = batches.toList()

    fun clear() = batches.clear()
}

/** Used by `POST /server/stop` and by the app's Stop button. */
interface ServerLifecycle {
    /** Publishes `server.stopping`, closes the sockets after the grace time, then stops the engine. */
    fun stop(reason: StopReason)
}

/** Installs plugins and mounts the whole route table of DESIGN.md (stage T3 subset). */
fun Application.leggioModule(context: ServerContext) {
    install(ContentNegotiation) { json(ServerJson, ContentType.Application.Json) }
    install(WebSockets) {
        pingPeriodMillis = PING_MS
        timeoutMillis = TIMEOUT_MS
    }
    install(
        createApplicationPlugin("LeggioFailures") {
            on(CallFailed) { call, cause -> if (cause !is CancellationException) call.respondFailure(context, cause) }
        },
    )
    installBodyLimits(context)
    install(PartialContent)
    install(AutoHeadResponse)
    mountRoutes(context)
}

/** A started or startable server. */
class LeggioServer internal constructor(
    private val deps: ServerDeps,
    private val config: ServerConfig,
) : ServerLifecycle {
    private var engine: EmbeddedServer<*, *>? = null
    private var context: ServerContext? = null
    private var watchdog: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val idleLock = Any()

    /** The port really bound, available after [start]. */
    var boundPort: Int = config.port
        private set

    @Synchronized
    fun start(): LeggioServer {
        val context = ServerContext(deps, config, this)
        val server =
            embeddedServer(CIO, port = config.port, host = config.host) { leggioModule(context) }
        server.start(wait = false)
        boundPort =
            runBlocking {
                server.engine
                    .resolvedConnectors()
                    .first()
                    .port
            }
        this.context = context
        engine = server
        // A started server counts as activity: the idle timeout runs from now, not from an older request.
        deps.idle.touch()
        watchdog = scope.launch { watchIdle() }
        return this
    }

    /** Runs [checkIdleNow] every few seconds until the server is stopped (reason `idle` when nothing was asked for the whole timeout). */
    private suspend fun watchIdle() {
        while (isRunning) {
            delay(IDLE_CHECK_MS)
            checkIdleNow()
        }
    }

    /** True from [start] until the server is stopped. */
    val isRunning: Boolean get() = engine != null

    /**
     * T5 (US-5.03): one idle check, what the watchdog does every few seconds: `deps.idle.check()`; on
     * `IdleState.Expired` calls `stop(StopReason.IDLE)` and `deps.onStopRequested(StopReason.IDLE)`. Tests call it
     * after advancing the fake clock. Replaces the T3 `watchIdle` loop, which must call this method.
     */
    fun checkIdleNow() {
        synchronized(idleLock) {
            if (!isRunning) return
            if (deps.idle.check() == IdleState.Expired) {
                stop(StopReason.IDLE)
                deps.onStopRequested(StopReason.IDLE)
            }
        }
    }

    /**
     * Every route this server answers under `/api/v1` (the WebSocket included, listed as `GET /api/v1/events`),
     * method plus path template. Excludes the demo control routes and the static pages. Valid after [start]. A test checks that
     * `AuthorizationPolicy.ruleFor` has a rule for each of them (T4 "Verify first" 1).
     */
    fun registeredRoutes(): List<RegisteredRoute> {
        val application = engine?.application ?: return emptyList()
        return listRoutes(application.routing { }).filter { it.path.startsWith(ApiPaths.BASE) }
    }

    /** Stops at once, without events. Safe to call twice. */
    @Synchronized
    fun stopNow() {
        watchdog?.cancel()
        watchdog = null
        engine?.stop(gracePeriodMillis = 0, timeoutMillis = 1000)
        engine = null
        context?.hub?.close()
        context = null
    }

    override fun stop(reason: StopReason) {
        if (engine != null) {
            deps.bus.publish(DomainEvent.ServerStopping(config.stopGraceSeconds, reason))
            Thread.sleep(config.stopGraceSeconds * 1000L + FLUSH_MS)
        }
        stopNow()
        deps.access.stopServer()
    }

    private companion object {
        const val FLUSH_MS = 300L
        const val IDLE_CHECK_MS = 15_000L
    }
}

/** Entry point of the server module (US-3.01). Does not start anything until [LeggioServer.start]. */
fun createServer(
    deps: ServerDeps,
    config: ServerConfig,
): LeggioServer = LeggioServer(deps, config)
