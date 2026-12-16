package app.leggio.server.routes

import app.leggio.core.model.Annotation
import app.leggio.core.model.Outcome
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.AnnotationDto
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.GuestsDto
import app.leggio.server.api.StatePutDto
import app.leggio.server.api.annotationKind
import app.leggio.server.api.toDto
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** `POST /__demo/guests` body: a guest that was approved "when the server ran before". Shelves are named, not by id. */
@Serializable
data class DemoGuestRequestDto(
    val name: String,
    val canDownload: Boolean = false,
    val canUpload: Boolean = false,
    val shelfNames: List<String> = emptyList(),
    val deviceLabel: String? = null,
)

/** Answer: the guest and the credentials of its device (put them in localStorage, then enter with the code only). */
@Serializable
data class DemoGuestDto(
    val profileId: String,
    val deviceId: String,
    val deviceSecret: String,
)

/** `PUT /__demo/phone/guests/{profileId}/shelves` body. */
@Serializable
data class DemoShelvesDto(
    val shelfNames: List<String>,
)

/** `PUT /__demo/phone/guests/{profileId}/permissions` body; a missing field is left as it is. */
@Serializable
data class DemoPermissionsDto(
    val canDownload: Boolean? = null,
    val canUpload: Boolean? = null,
)

/** T4 control routes of the demo server: what the phone does with guests, and what guests do in their own browsers. */
internal fun Route.demoGuestRoutes(context: ServerContext) {
    val d = ApiPaths.DEMO
    val deps = context.deps

    suspend fun RoutingContext.backend(): DemoBackend? =
        context.config.demoBackend().also { if (it == null) call.fail(HttpStatusCode.NotFound, "not_found", "no demo backend") }

    // The phone's "Guest" button on a waiting request.
    post("$d/approve-guest/{id}") {
        val b = backend() ?: return@post
        when (b.phone.approveAsGuest(call.parameters["id"].orEmpty())) {
            is Outcome.Ok -> call.respond(JsonObject(emptyMap()))
            is Outcome.Failed -> call.notFound(context)
        }
    }
    post("$d/guests") {
        val b = backend() ?: return@post
        val body =
            runCatching { ServerJson.decodeFromString(DemoGuestRequestDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post call.badRequest(context)
        call.respond(b.trustedGuest(body))
    }
    get("$d/phone/guests") {
        backend() ?: return@get
        call.respond(GuestsDto(deps.guests.list().map { it.toDto() }))
    }
    put("$d/phone/guests/{profileId}/shelves") {
        val b = backend() ?: return@put
        val body =
            runCatching { ServerJson.decodeFromString(DemoShelvesDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        val ids =
            deps.shelves
                .list()
                .filter { it.name in body.shelfNames }
                .map { it.id }
        answerUnit(b.phone.shareShelves(call.parameters["profileId"].orEmpty(), ids), context)
    }
    put("$d/phone/guests/{profileId}/permissions") {
        val b = backend() ?: return@put
        val body =
            runCatching { ServerJson.decodeFromString(DemoPermissionsDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        when (b.phone.setGuestPermissions(call.parameters["profileId"].orEmpty(), body.canDownload, body.canUpload)) {
            is Outcome.Ok -> call.respond(JsonObject(emptyMap()))
            is Outcome.Failed -> call.notFound(context)
        }
    }
    // A guest highlights something in their own browser (seeding without a second browser context).
    put("$d/guest/{profileId}/annotation") {
        val b = backend() ?: return@put
        val profileId = call.parameters["profileId"].orEmpty()
        val dto =
            runCatching { ServerJson.decodeFromString(AnnotationDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        val kind = annotationKind(dto.kind) ?: return@put call.badRequest(context)
        val saved =
            deps.annotationsFor(profileId, "local").save(
                Annotation(
                    dto.id,
                    dto.bookId,
                    profileId,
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
        b.phone.announceAnnotation(saved)
        call.respond(saved.toDto())
    }
    put("$d/guest/{profileId}/state/{bookId}") {
        val b = backend() ?: return@put
        val profileId = call.parameters["profileId"].orEmpty()
        val bookId = call.parameters["bookId"].orEmpty()
        if (deps.books.get(bookId) == null) return@put call.notFound(context)
        val body =
            runCatching { ServerJson.decodeFromString(StatePutDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        deps.readingFor(profileId, "local").savePosition(bookId, body.locator.toString(), body.progression)
        b.phone.announceState(profileId, bookId, body.locator.toString(), body.progression)
        call.respond(JsonObject(emptyMap()))
    }
}

private suspend fun RoutingContext.answerUnit(
    outcome: Outcome<Unit>,
    context: ServerContext,
) {
    when (outcome) {
        is Outcome.Ok -> call.respond(JsonObject(emptyMap()))
        is Outcome.Failed -> call.notFound(context)
    }
}
