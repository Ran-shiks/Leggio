package app.leggio.server.testing

import app.leggio.core.MessageCatalog
import app.leggio.core.event.InMemoryEventBus
import app.leggio.core.model.NetworkAddress
import app.leggio.core.model.NetworkKind
import app.leggio.core.model.ServerSettings
import app.leggio.core.model.StopReason
import app.leggio.core.port.DomainEventBus
import app.leggio.core.service.AccessService
import app.leggio.core.service.AnnotationService
import app.leggio.core.service.BackupService
import app.leggio.core.service.BookDeleter
import app.leggio.core.service.BookEditor
import app.leggio.core.service.BookVisibility
import app.leggio.core.service.BootstrapService
import app.leggio.core.service.ClockOffsetTracker
import app.leggio.core.service.ColorLabelService
import app.leggio.core.service.DeviceService
import app.leggio.core.service.GuestService
import app.leggio.core.service.IdleShutdownService
import app.leggio.core.service.ImportService
import app.leggio.core.service.LibraryService
import app.leggio.core.service.MarkdownExporter
import app.leggio.core.service.OverlayService
import app.leggio.core.service.ReaderSettingsService
import app.leggio.core.service.ReadingService
import app.leggio.core.service.ServerSettingsService
import app.leggio.core.service.ShelfService
import app.leggio.core.service.SyncService
import app.leggio.core.service.UploadService
import app.leggio.core.testing.FakeNetworkAddressProvider
import app.leggio.core.testing.InMemoryAppliedOps
import app.leggio.server.ServerConfig
import app.leggio.server.ServerDeps
import app.leggio.server.createServer
import app.leggio.server.demo.DemoControl
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import java.io.File

/** Options of [TestServerFactory.create]. Defaults match the stories' backgrounds. */
class TestServerOptions(
    /** The code the next start will use. */
    val code: String = "481902",
    val settings: ServerSettings = ServerSettings(),
    val networks: List<NetworkAddress> = listOf(NetworkAddress("192.168.1.23", NetworkKind.WIFI, "wlan0")),
    /** Serve the built web pages (see the design notes); null for API-only tests. */
    val webRoot: File? = null,
    /** Mounts the `/__demo` control routes (demo server only). */
    val demo: Boolean = false,
    /** 0 = a random free port. */
    val port: Int = 0,
    /** Called after `POST /server/stop` stopped the server (the demo process exits here). */
    val onStopRequested: ((StopReason) -> Unit)? = null,
)

/**
 * Builds the whole server in memory: real T1/T2/T3 services over fake ports, a fake clock, a recording approval
 * notifier, fake networks, on a random free port. Nothing here touches the phone, Android or the disk.
 * See the design notes.
 */
object TestServerFactory {
    fun create(options: TestServerOptions = TestServerOptions()): TestServer {
        val clock = FakeClock(real = options.demo)
        val ids = FakeIdGenerator()
        val random = FakeAccessRandom(options.code)
        val notifier = FakeApprovalNotifier()
        val network = FakeNetworkAddressProvider(options.networks)
        val bus: DomainEventBus = InMemoryEventBus()
        val stopRequests = mutableListOf<StopReason>()
        val restoreCount =
            java.util.concurrent.atomic
                .AtomicInteger()
        val repos = TestRepositories(options.settings)
        BootstrapService(repos.profiles, repos.devices, repos.settings, repos.colorLabels, clock).start()

        val access =
            AccessService(
                repos.devices,
                repos.approvals,
                repos.sessions,
                repos.serverSettings,
                notifier,
                random,
                Sha256Hasher(),
                clock,
                ids,
            )
        val phoneReading = ReadingService(repos.states, repos.books, clock)
        val phoneAnnotations = AnnotationService(repos.annotations, clock, ids)
        val phoneLibrary = LibraryService(repos.books, repos.shelves, repos.states)
        val shelfService = ShelfService(repos.shelves, clock, ids)
        val importService = ImportService(repos.books, repos.files, repos.pdf, clock, ids)

        val visibility = BookVisibility(repos.profiles, repos.books, repos.shelves, repos.guestStore)
        val guests =
            GuestService(
                repos.profiles,
                repos.guestStore,
                repos.devices,
                repos.guestStore,
                repos.guestStore,
                repos.guestStore,
                repos.guestStore,
                repos.sessions,
                repos.shelves,
                access,
                bus,
                clock,
                ids,
            )
        val overlays = OverlayService(repos.profiles, repos.guestStore, repos.annotations, visibility)

        // T5: offline sync, idle countdown, backup.
        val sync =
            SyncService(
                repos.annotations,
                repos.states,
                repos.books,
                visibility,
                InMemoryAppliedOps(),
                ClockOffsetTracker(clock),
                repos.devices,
                bus,
                clock,
            )
        val idleNotices = FakeIdleNotifier()
        val idle = IdleShutdownService(clock, repos.serverSettings, bus, idleNotices)
        val backup =
            BackupService(InMemoryBackupStore(repos), repos.settings, repos.serverSettings, repos.profiles, { TEST_APP_VERSION }, clock)

        val deps =
            ServerDeps(
                clock = clock,
                messages = MessageCatalog.load("en"),
                books = repos.books,
                shelfRepository = repos.shelves,
                files = repos.files,
                bus = bus,
                access = access,
                devices = DeviceService(repos.devices, repos.sessions, bus, clock),
                serverSettings = ServerSettingsService(repos.serverSettings),
                library = phoneLibrary,
                shelves = shelfService,
                editor = BookEditor(repos.books, repos.files),
                deleter = BookDeleter(repos.books, repos.files),
                upload =
                    UploadService(
                        repos.books,
                        repos.shelves,
                        repos.files,
                        repos.pdf,
                        repos.serverSettings,
                        bus,
                        clock,
                        ids,
                    ),
                colorLabels = ColorLabelService(repos.colorLabels),
                exporter = MarkdownExporter(repos.books, repos.annotations, repos.colorLabels),
                readerSettings = ReaderSettingsService(repos.deviceSettings),
                guests = guests,
                overlays = overlays,
                visibility = visibility,
                sync = sync,
                backup = backup,
                idle = idle,
                onRestored = {
                    restoreCount.incrementAndGet()
                    // The demo server stands for the app restarting after a restore: every session ends (T5-notes).
                    if (options.demo) {
                        random.queueCode(options.code)
                        access.startServer()
                    }
                },
                readingFor = { profile, device -> ReadingService(repos.states, repos.books, clock, profile, device) },
                annotationsFor = { profile, device -> AnnotationService(repos.annotations, clock, ids, profile, device) },
                onStopRequested = { reason ->
                    stopRequests += reason
                    options.onStopRequested?.invoke(reason)
                },
            )
        // Honours X-Test-Remote-Addr ONLY here; the real server uses the socket address.
        var created: TestServer? = null
        val config =
            ServerConfig(
                host = "127.0.0.1",
                port = options.port,
                demo = options.demo,
                webRoot = options.webRoot,
                remoteAddress = ::testRemoteAddress,
                stopGraceSeconds = if (options.demo) 1 else 0,
                demoBackend = { if (options.demo) created?.let { DemoControl(it, options) } else null },
            )
        val server = createServer(deps, config)
        return TestServer(
            server,
            deps,
            repos,
            clock,
            random,
            notifier,
            network,
            bus,
            PhoneSide(deps, repos, phoneReading, phoneAnnotations, phoneLibrary, shelfService, importService, access, bus),
            stopRequests,
            idleNotices,
            restoreCount,
        ).also { created = it }
    }

    private fun testRemoteAddress(call: ApplicationCall): String =
        call.request.headers[TEST_REMOTE_ADDR_HEADER] ?: call.request.origin.remoteHost

    /** `appVersion` written into test backups. */
    const val TEST_APP_VERSION = "1.0.0-test"

    /** Request header that sets the client IP seen by the server. Honoured only by servers made here. */
    const val TEST_REMOTE_ADDR_HEADER = "X-Test-Remote-Addr"
}
