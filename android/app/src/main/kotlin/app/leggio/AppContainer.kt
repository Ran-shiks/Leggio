package app.leggio

import android.content.Context
import app.leggio.core.MessageCatalog
import app.leggio.core.event.InMemoryEventBus
import app.leggio.core.port.BatteryOptimisationAdvisor
import app.leggio.core.port.Clock
import app.leggio.core.port.DomainEventBus
import app.leggio.core.port.IdleNotifier
import app.leggio.core.port.NetworkAddressProvider
import app.leggio.core.port.ServerController
import app.leggio.core.service.AccessService
import app.leggio.core.service.AnnotationService
import app.leggio.core.service.BackupService
import app.leggio.core.service.BatteryOptimisationService
import app.leggio.core.service.BookDeleter
import app.leggio.core.service.BookEditor
import app.leggio.core.service.BookVisibility
import app.leggio.core.service.BootstrapService
import app.leggio.core.service.ClockOffsetTracker
import app.leggio.core.service.ColorLabelService
import app.leggio.core.service.CoverQuality
import app.leggio.core.service.DeviceService
import app.leggio.core.service.GuestService
import app.leggio.core.service.IdleShutdownService
import app.leggio.core.service.ImportService
import app.leggio.core.service.LibraryService
import app.leggio.core.service.MarkdownExporter
import app.leggio.core.service.OverlayService
import app.leggio.core.service.ReaderSettingsService
import app.leggio.core.service.ReadingService
import app.leggio.core.service.ServerAddressService
import app.leggio.core.service.ServerSettingsService
import app.leggio.core.service.ShelfService
import app.leggio.core.service.SyncService
import app.leggio.core.service.UploadService
import app.leggio.data.DataModule
import app.leggio.data.files.AndroidCoverImageDecoder
import app.leggio.hosting.AndroidAppVersion
import app.leggio.hosting.AndroidBatteryAdvisor
import app.leggio.hosting.AndroidIdleNotifier
import app.leggio.hosting.AndroidNetworkAddressProvider
import app.leggio.hosting.AndroidServerController
import app.leggio.hosting.ApprovalInbox
import app.leggio.hosting.PublishingAnnotationRepository
import app.leggio.hosting.PublishingBookRepository
import app.leggio.hosting.PublishingReadingStateRepository
import app.leggio.hosting.PublishingShelfRepository
import app.leggio.hosting.SecureAccessRandom
import app.leggio.hosting.ServerNotifier
import app.leggio.hosting.Sha256SecretHasher
import app.leggio.hosting.WebAssets
import app.leggio.server.ServerConfig
import app.leggio.server.ServerDeps
import app.leggio.server.createServer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Wires the domain services to the Room database and the file store.
 * `databaseName = null` gives an in-memory database: instrumented tests use it (see the design notes).
 * Tests also pass fakes for the server controller and the network; production uses the defaults (null).
 */
class AppContainer(
    context: Context,
    databaseName: String? = "leggio.db",
    serverController: ServerController? = null,
    networkAddressProvider: NetworkAddressProvider? = null,
    /** T5: tests pass fakes (the design notes "T5 additions"); production uses the Android implementations. */
    batteryAdvisor: BatteryOptimisationAdvisor? = null,
    idleNotifier: IdleNotifier? = null,
) {
    private val appContext = context.applicationContext
    val data = DataModule(appContext, databaseName)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })
    val clock: Clock = data.clock

    /** Changes made by the phone and by the server are announced here; the server forwards them to browsers. */
    val eventBus: DomainEventBus = InMemoryEventBus()

    private val books = PublishingBookRepository(data.books, eventBus)
    private val shelfRepo = PublishingShelfRepository(data.shelves, eventBus)
    private val states = PublishingReadingStateRepository(data.readingStates, eventBus)
    private val annotationRepo = PublishingAnnotationRepository(data.annotations, eventBus)

    val bootstrap = BootstrapService(data.profiles, data.devices, data.settings, data.colorLabels, data.clock)
    val importService =
        ImportService(
            books,
            data.fileStore,
            data.pdfInspector,
            data.clock,
            data.ids,
            coverQuality = CoverQuality(AndroidCoverImageDecoder()),
        )
    val library = LibraryService(books, shelfRepo, states)
    val shelves = ShelfService(shelfRepo, data.clock, data.ids)
    val editor = BookEditor(books, data.fileStore)
    val deleter = BookDeleter(books, data.fileStore)
    val reading = ReadingService(states, books, data.clock)
    val annotations = AnnotationService(annotationRepo, data.clock, data.ids)
    val colorLabels = ColorLabelService(data.colorLabels)
    val exporter = MarkdownExporter(data.books, data.annotations, data.colorLabels)
    val readerSettings = ReaderSettingsService(data.deviceSettings)

    // ---- T3: access, devices, server ----
    val approvalInbox = ApprovalInbox()
    val approvals = data.approvals
    val sessions = data.sessions
    private val deviceAccess = data.deviceAccess
    private val serverSettingsRepo = data.serverSettings

    val access =
        AccessService(
            deviceAccess,
            approvals,
            sessions,
            serverSettingsRepo,
            approvalInbox,
            SecureAccessRandom(),
            Sha256SecretHasher(),
            data.clock,
            data.ids,
        )
    val devices = DeviceService(deviceAccess, sessions, eventBus, data.clock)

    // ---- T4: guests ----
    val visibility = BookVisibility(data.profiles, data.books, data.shelves, data.guestStore)
    val guests =
        GuestService(
            data.profiles,
            data.guestStore,
            deviceAccess,
            data.guestStore,
            data.guestStore,
            data.guestStore,
            data.guestStore,
            sessions,
            data.shelves,
            access,
            eventBus,
            data.clock,
            data.ids,
        )
    val overlays = OverlayService(data.profiles, data.guestStore, data.annotations, visibility)
    val serverSettings = ServerSettingsService(serverSettingsRepo)

    // ---- T5: offline sync, idle shutdown, backup, battery ----
    val sync =
        SyncService(
            data.annotations,
            data.readingStates,
            data.books,
            visibility,
            data.appliedOps,
            ClockOffsetTracker(data.clock),
            deviceAccess,
            eventBus,
            data.clock,
        )
    val idle =
        IdleShutdownService(
            data.clock,
            serverSettingsRepo,
            eventBus,
            idleNotifier ?: AndroidIdleNotifier(appContext),
        )
    val backup =
        BackupService(
            data.backupStore,
            data.settings,
            serverSettingsRepo,
            data.profiles,
            AndroidAppVersion(appContext),
            data.clock,
        )
    val battery = BatteryOptimisationService(batteryAdvisor ?: AndroidBatteryAdvisor(appContext), data.settings)
    val networkAddresses: NetworkAddressProvider = networkAddressProvider ?: AndroidNetworkAddressProvider(appContext)
    val serverController: ServerController =
        serverController
            ?: AndroidServerController(
                appContext,
                appScope,
                networkAddresses,
                ServerAddressService(),
                serverSettings,
                access,
                data.clock,
                ::buildServer,
            )
    val notifier = ServerNotifier(appContext, appScope, this.serverController.status, approvalInbox, data.clock).also { it.start() }

    private val webAssets = WebAssets(appContext)

    /** After a restore the server restarts: every session ends, approved devices enter again with the new code (T5-notes). */
    suspend fun restartServer() {
        if (!serverController.status.value.running) return
        delay(RESTART_DELAY_MS)
        val android = serverController as? AndroidServerController
        if (android != null) {
            android.restart()
        } else {
            serverController.stop()
            serverController.start()
        }
    }

    private fun buildServer(port: Int) = createServer(serverDeps(), ServerConfig(port = port, webRoot = webAssets.root()))

    private fun serverDeps() =
        ServerDeps(
            clock = data.clock,
            messages =
                MessageCatalog.load(
                    if (java.util.Locale
                            .getDefault()
                            .language == "it"
                    ) {
                        "it"
                    } else {
                        "en"
                    },
                ),
            books = data.books,
            shelfRepository = data.shelves,
            files = data.fileStore,
            bus = eventBus,
            access = access,
            devices = devices,
            serverSettings = serverSettings,
            library = LibraryService(data.books, data.shelves, data.readingStates),
            shelves = ShelfService(data.shelves, data.clock, data.ids),
            editor = BookEditor(data.books, data.fileStore),
            deleter = BookDeleter(data.books, data.fileStore),
            upload =
                UploadService(
                    data.books,
                    data.shelves,
                    data.fileStore,
                    data.pdfInspector,
                    serverSettingsRepo,
                    eventBus,
                    data.clock,
                    data.ids,
                ),
            colorLabels = colorLabels,
            exporter = exporter,
            readerSettings = readerSettings,
            guests = guests,
            overlays = overlays,
            visibility = visibility,
            sync = sync,
            backup = backup,
            idle = idle,
            readingFor = { profile, device -> ReadingService(data.readingStates, data.books, data.clock, profile, device) },
            annotationsFor = { profile, device -> AnnotationService(data.annotations, data.clock, data.ids, profile, device) },
            onRestored = { appScope.launch { restartServer() } },
            onStopRequested = {
                appScope.launch { (this@AppContainer.serverController as? AndroidServerController)?.finishStop() }
            },
        )
}

private const val RESTART_DELAY_MS = 2_500L
