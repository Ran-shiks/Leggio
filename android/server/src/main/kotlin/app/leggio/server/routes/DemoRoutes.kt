package app.leggio.server.routes

import app.leggio.core.model.Annotation
import app.leggio.core.model.Outcome
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.AnnotationDto
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.ReaderSettingsDto
import app.leggio.server.api.StatePutDto
import app.leggio.server.api.annotationKind
import app.leggio.server.api.parseJsonOrEmpty
import app.leggio.server.api.toDto
import app.leggio.server.testing.PhoneSide
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** `GET /__demo/state`. */
@Serializable
data class DemoStateDto(
    val code: String?,
    val pending: List<DemoPendingDto>,
    val connected: Int,
)

@Serializable
data class DemoPendingDto(
    val id: String,
    val label: String,
    val remoteAddress: String,
)

/** `POST /__demo/trusted-device` body and answer: a device that was approved "when the server ran before". */
@Serializable
data class DemoTrustedRequestDto(
    val label: String,
)

@Serializable
data class DemoTrustedDeviceDto(
    val deviceId: String,
    val deviceSecret: String,
)

/** `POST /__demo/phone/import` body: a file name from features/fixtures/generated, e.g. "middlemarch.epub". */
@Serializable
data class DemoImportDto(
    val fixture: String,
)

/** What the demo routes act on: the phone's side of a demo server (built by the demo and test factories). */
interface DemoBackend {
    val phone: PhoneSide

    /** Fresh demo data, no sessions, no devices, the same access code. */
    fun reset()

    /** A device approved as admin "when the server ran before". */
    fun trustedDevice(label: String): DemoTrustedDeviceDto

    /** T4: a guest profile with one approved device, shelves shared by name. */
    fun trustedGuest(request: DemoGuestRequestDto): DemoGuestDto
}

/**
 * Control API that exists ONLY with `--demo` (`ServerConfig.demo`), for `@web` tests and manual play. It stands for
 * "what happens on the phone": approving, importing, reading, highlighting. It is not part of the product contract.
 */
internal fun Route.demoRoutes(context: ServerContext) {
    val d = ApiPaths.DEMO
    val deps = context.deps

    suspend fun RoutingContext.backend(): DemoBackend? =
        context.config.demoBackend().also { if (it == null) call.fail(HttpStatusCode.NotFound, "not_found", "no demo backend") }

    demoGuestRoutes(context)
    demoT5Routes(context)

    get("$d/state") {
        val b = backend() ?: return@get
        val pending = b.phone.pendingRequests().map { DemoPendingDto(it.id, it.label, it.remoteAddress) }
        call.respond(DemoStateDto(deps.access.currentCode(), pending, deps.access.connectedCount()))
    }
    post("$d/approve/{id}") {
        val b = backend() ?: return@post
        answer(b.phone.approveAsAdmin(call.parameters["id"].orEmpty()), context)
    }
    post("$d/reject/{id}") {
        val b = backend() ?: return@post
        answer(b.phone.reject(call.parameters["id"].orEmpty()), context)
    }
    post("$d/reset") {
        val b = backend() ?: return@post
        b.reset()
        context.unreachable = false
        context.syncLog.clear()
        deps.idle.keepRunning()
        call.respond(JsonObject(emptyMap()))
    }
    post("$d/trusted-device") {
        val b = backend() ?: return@post
        val body =
            runCatching { ServerJson.decodeFromString(DemoTrustedRequestDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post call.badRequest(context)
        call.respond(b.trustedDevice(body.label))
    }
    post("$d/phone/import") {
        val b = backend() ?: return@post
        val body =
            runCatching { ServerJson.decodeFromString(DemoImportDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post call.badRequest(context)
        if (body.fixture.contains('/') || body.fixture.contains("..")) return@post call.badRequest(context)
        val bytes =
            runCatching {
                app.leggio.server.testing.Fixtures
                    .bytes(body.fixture)
            }.getOrNull() ?: return@post call.notFound(context)
        val book = b.phone.importFile(body.fixture, bytes).firstOrNull()
        if (book == null) {
            call.fail(HttpStatusCode.Conflict, "duplicate", context.text("import.reason.duplicate"))
        } else {
            call.respond(HttpStatusCode.Created, book.toDto(null, emptyList()))
        }
    }
    put("$d/phone/annotation") {
        val b = backend() ?: return@put
        val dto =
            runCatching { ServerJson.decodeFromString(AnnotationDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        val kind = annotationKind(dto.kind) ?: return@put call.badRequest(context)
        val saved =
            b.phone.saveAnnotation(
                Annotation(
                    dto.id,
                    dto.bookId,
                    OWNER_PROFILE_ID,
                    kind,
                    dto.color,
                    dto.locator.toString(),
                    dto.quote,
                    dto.note,
                    dto.createdAt,
                    dto.updatedAt,
                    null,
                    "local",
                ),
            )
        call.respond(saved.toDto())
    }
    delete("$d/phone/annotation/{id}") {
        val b = backend() ?: return@delete
        val id = call.parameters["id"].orEmpty()
        val found = deps.books.list().firstNotNullOfOrNull { book -> b.phone.annotationsOf(book.id).firstOrNull { it.id == id } }
        if (found == null) return@delete call.notFound(context)
        b.phone.deleteAnnotation(found)
        call.respond(HttpStatusCode.NoContent)
    }
    put("$d/phone/state/{bookId}") {
        val b = backend() ?: return@put
        val bookId = call.parameters["bookId"].orEmpty()
        if (deps.books.get(bookId) == null) return@put call.notFound(context)
        val body =
            runCatching { ServerJson.decodeFromString(StatePutDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        b.phone.readUpTo(bookId, body.locator.toString(), body.progression)
        call.respond(JsonObject(emptyMap()))
    }
    get("$d/phone/library") {
        val b = backend() ?: return@get
        call.respond(b.phone.library().map { it.book.toDto(it.state, deps.shelfRepository.shelfIds(it.book.id)) })
    }
    get("$d/phone/shelves") {
        backend() ?: return@get
        call.respond(deps.shelves.list().map { it.toDto(deps.shelves.bookIds(it.id).size) })
    }
    get("$d/phone/annotations/{bookId}") {
        val b = backend() ?: return@get
        call.respond(
            b.phone
                .annotationsOf(call.parameters["bookId"].orEmpty())
                .filter { it.deletedAt == null }
                .map { it.toDto() },
        )
    }
    get("$d/phone/settings") {
        backend() ?: return@get
        call.respond(ReaderSettingsDto(deps.readerSettings.get("local")?.let { parseJsonOrEmpty(it) }))
    }
    put("$d/phone/settings") {
        backend() ?: return@put
        val body = call.receiveJsonObject() ?: return@put call.badRequest(context)
        val settings = body["settings"] ?: body
        deps.readerSettings.save("local", settings.toString())
        call.respond(ReaderSettingsDto(settings))
    }
    get("$d/phone/server-settings") {
        backend() ?: return@get
        call.respond(deps.serverSettings.get().toDto())
    }
}

private suspend fun RoutingContext.answer(
    outcome: Outcome<Unit>,
    context: ServerContext,
) {
    when (outcome) {
        is Outcome.Ok -> call.respond(JsonObject(emptyMap()))
        is Outcome.Failed -> call.notFound(context)
    }
}
