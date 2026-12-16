package app.leggio.server.routes

import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Role
import app.leggio.core.model.Session
import app.leggio.core.port.DomainEventBus
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.AnnotationDeletedPayload
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.EventFrame
import app.leggio.server.api.EventNames
import app.leggio.server.api.HeartbeatFrame
import app.leggio.server.api.ServerStoppingPayload
import app.leggio.server.api.StateChangedPayload
import app.leggio.server.api.parseJsonOrEmpty
import app.leggio.server.api.toDto
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.webSocket
import io.ktor.util.AttributeKey
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement

private const val KEPT_EVENTS = 512

/**
 * Listens to the [DomainEventBus] from the moment the server starts and keeps the latest events with a running
 * number, so a WebSocket that is still being set up can ask for everything published after its HTTP request arrived.
 */
class EventHub(
    bus: DomainEventBus,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val kept = ArrayDeque<Pair<Long, DomainEvent>>()
    private var counter = 0L
    private val latest = MutableStateFlow(0L)

    init {
        // UNDISPATCHED: subscribed before the constructor returns, so no event published after it is lost.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            bus.events().collect { event ->
                synchronized(lock) {
                    counter++
                    kept.addLast(counter to event)
                    while (kept.size > KEPT_EVENTS) kept.removeFirst()
                    latest.value = counter
                }
            }
        }
    }

    /** Number of the last event so far. */
    val position: Long get() = synchronized(lock) { counter }

    /** Emits the number of the newest event whenever there is one. */
    val newest: StateFlow<Long> get() = latest

    fun after(position: Long): List<Pair<Long, DomainEvent>> = synchronized(lock) { kept.filter { it.first > position } }

    override fun close() {
        scope.cancel()
    }
}

private val StartPosition = AttributeKey<Long>("leggio.events.start")
private val SessionKey = AttributeKey<Session>("leggio.events.session")

/** WebSocket `/api/v1/events`: cookie session required; frames are `EventFrame`; the browser may send `HeartbeatFrame`. */
internal fun Route.eventsRoute(context: ServerContext) {
    route(ApiPaths.EVENTS) {
        // Before the upgrade: no valid cookie is a plain 401; the position lets the socket replay what happens during set-up.
        install(
            createRouteScopedPlugin("LeggioEventsAuth") {
                onCall { call ->
                    call.requireSession(context)?.let {
                        call.attributes.put(SessionKey, it)
                        call.attributes.put(StartPosition, context.hub.position)
                    }
                }
            },
        )
        webSocket {
            val session = call.attributes[SessionKey]
            context.sockets += this
            val reader =
                launch {
                    for (frame in incoming) {
                        if (frame is Frame.Text) heartbeat(context, session, frame.readText())
                    }
                }
            val pump = launch { pump(context, session, call.attributes[StartPosition]) }
            try {
                reader.join()
            } finally {
                pump.cancel()
                context.sockets -= this
            }
        }
    }
}

private fun heartbeat(
    context: ServerContext,
    session: Session,
    text: String,
) {
    val frame = runCatching { ServerJson.decodeFromString(HeartbeatFrame.serializer(), text) }.getOrNull() ?: return
    if (frame.type != EventNames.HEARTBEAT) return
    if (context.deps.access.session(session.token) != null) context.deps.idle.touch()
    // T5: the browser clock for the offset (US-5.02). Clients that send no `clientTime` (T3/T4) are untouched.
    frame.clientTime?.let { context.deps.sync.recordHeartbeat(session.deviceId, it) }
}

private suspend fun DefaultWebSocketServerSession.pump(
    context: ServerContext,
    session: Session,
    start: Long,
) {
    var cursor = start
    context.hub.newest.collect {
        val batch = context.hub.after(cursor)
        if (batch.isEmpty()) return@collect
        cursor = batch.last().first
        // A revocation of this device in the batch wins: the session is already gone, so older events of the same
        // batch (the hub may still replay events published before the socket opened) must not close the socket
        // before the revocation frame is sent.
        val revocation = batch.map { it.second }.firstOrNull { it is DomainEvent.SessionRevoked && it.deviceId == session.deviceId }
        if (revocation != null) {
            frameFor(context, revocation, session)?.let { send(Frame.Text(ServerJson.encodeToString(it))) }
            close(CloseReason(CloseReason.Codes.NORMAL, "revoked"))
            return@collect
        }
        for ((_, event) in batch) {
            // A session that no longer exists (server restarted, demo reset) gets nothing more.
            if (context.deps.access.session(session.token) == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "session ended"))
                return@collect
            }
            frameFor(context, event, session)?.let { send(Frame.Text(ServerJson.encodeToString(it))) }
        }
    }
}

/**
 * The frame a browser of [session] receives for [event], or null when the event is not for it. Annotation and
 * state events belong to one profile; the admin also gets the annotation events of a guest on a book where
 * "Show notes of ..." is on (read-only). Library changes reach everyone they may concern (US-4.02, 4.03, 4.06).
 */
private fun frameFor(
    context: ServerContext,
    event: DomainEvent,
    session: Session,
): EventFrame? {
    fun frame(
        name: String,
        payload: JsonElement,
    ) = EventFrame(name = name, payload = payload)

    fun overlayOn(
        bookId: String,
        guestId: String,
    ) = session.role == Role.OWNER &&
        guestId in context.deps.overlays.shownGuestIds(bookId) &&
        context.deps.visibility.canSee(guestId, bookId)

    return when (event) {
        is DomainEvent.AnnotationChanged -> {
            val annotation = event.annotation
            when {
                annotation.profileId == session.profileId ->
                    frame(EventNames.ANNOTATION_CHANGED, ServerJson.encodeToJsonElement(annotation.toDto()))
                overlayOn(annotation.bookId, annotation.profileId) -> {
                    val name =
                        context.deps.guests
                            .profileOf(annotation.profileId)
                            ?.name
                    val dto = annotation.toDto().copy(readOnly = true, profileId = annotation.profileId, profileName = name)
                    frame(EventNames.ANNOTATION_CHANGED, ServerJson.encodeToJsonElement(dto))
                }
                else -> null
            }
        }
        is DomainEvent.AnnotationDeleted ->
            event
                .takeIf { it.profileId == session.profileId || overlayOn(it.bookId, it.profileId) }
                ?.let { frame(EventNames.ANNOTATION_DELETED, ServerJson.encodeToJsonElement(AnnotationDeletedPayload(it.id, it.bookId))) }
        is DomainEvent.StateChanged ->
            event.takeIf { it.profileId == session.profileId && it.deviceId != session.deviceId }?.let {
                val locator = it.locatorJson?.let { json -> parseJsonOrEmpty(json) }
                frame(
                    EventNames.STATE_CHANGED,
                    ServerJson.encodeToJsonElement(StateChangedPayload(it.bookId, locator, it.progression, it.deviceLabel)),
                )
            }
        is DomainEvent.LibraryChanged ->
            event
                .takeIf {
                    it.profileId == null ||
                        it.profileId == session.profileId ||
                        session.role == Role.OWNER ||
                        it.profileId == OWNER_PROFILE_ID
                }?.let { frame(EventNames.LIBRARY_CHANGED, JsonObject(emptyMap())) }
        is DomainEvent.ServerStopping ->
            frame(EventNames.SERVER_STOPPING, ServerJson.encodeToJsonElement(ServerStoppingPayload(event.inSeconds, event.reason.wire)))
        is DomainEvent.SessionRevoked ->
            event.takeIf { it.deviceId == session.deviceId }?.let { frame(EventNames.SESSION_REVOKED, JsonObject(emptyMap())) }
    }
}
