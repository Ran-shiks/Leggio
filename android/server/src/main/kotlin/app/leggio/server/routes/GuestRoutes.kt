package app.leggio.server.routes

import app.leggio.core.model.Outcome
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.DemoteRequestDto
import app.leggio.server.api.GuestDto
import app.leggio.server.api.GuestsDto
import app.leggio.server.api.OverlayGuestDto
import app.leggio.server.api.OverlaysDto
import app.leggio.server.api.OverlaysPutDto
import app.leggio.server.api.ProfilePatchDto
import app.leggio.server.api.ProfileShelvesDto
import app.leggio.server.api.toDto
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/**
 * T4 routes:
 * `/profiles`, `/profiles/{id}`, `/profiles/{id}/shelves`, `/books/{id}/overlays`, `POST /devices/{id}/demote`.
 * Authorisation is NOT checked here: `AuthorizationPolicy` runs before the handler (owner only for all of these).
 */
internal fun Route.guestRoutes(context: ServerContext) {
    val deps = context.deps

    fun guestDto(profileId: String): GuestDto? = deps.guests.get(profileId)?.toDto()

    get(ApiPaths.PROFILES) {
        call.respond(GuestsDto(deps.guests.list().map { it.toDto() }))
    }

    patch(ApiPaths.PROFILE) {
        val id = call.parameters["id"].orEmpty()
        if (deps.guests.get(id) == null) return@patch call.notFound(context)
        val body =
            runCatching { ServerJson.decodeFromString(ProfilePatchDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@patch call.badRequest(context)
        if (body.name != null && body.name.isBlank()) return@patch call.badRequest(context)
        when (deps.guests.update(id, body.name, body.canDownload, body.canUpload)) {
            is Outcome.Ok -> call.respond(checkNotNull(guestDto(id)))
            is Outcome.Failed -> call.notFound(context)
        }
    }

    delete(ApiPaths.PROFILE) {
        when (deps.guests.delete(call.parameters["id"].orEmpty())) {
            is Outcome.Ok -> call.respond(HttpStatusCode.NoContent)
            is Outcome.Failed -> call.notFound(context)
        }
    }

    put(ApiPaths.PROFILE_SHELVES) {
        val id = call.parameters["id"].orEmpty()
        if (deps.guests.get(id) == null) return@put call.notFound(context)
        val body =
            runCatching { ServerJson.decodeFromString(ProfileShelvesDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        when (deps.guests.setShelves(id, body.shelfIds)) {
            is Outcome.Ok -> call.respond(ProfileShelvesDto(checkNotNull(deps.guests.get(id)).shelfIds))
            is Outcome.Failed -> call.badRequest(context)
        }
    }

    fun overlays(bookId: String) = OverlaysDto(deps.overlays.choices(bookId).map { OverlayGuestDto(it.guest.id, it.guest.name, it.shown) })

    get(ApiPaths.BOOK_OVERLAYS) {
        val id = call.parameters["id"].orEmpty()
        if (deps.books.get(id) == null) return@get call.notFound(context)
        call.respond(overlays(id))
    }

    put(ApiPaths.BOOK_OVERLAYS) {
        val id = call.parameters["id"].orEmpty()
        if (deps.books.get(id) == null) return@put call.notFound(context)
        val body =
            runCatching { ServerJson.decodeFromString(OverlaysPutDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        when (deps.overlays.setShown(id, body.profileIds)) {
            is Outcome.Ok -> call.respond(overlays(id))
            is Outcome.Failed -> call.badRequest(context)
        }
    }

    post(ApiPaths.DEVICE_DEMOTE) {
        val body =
            runCatching { ServerJson.decodeFromString(DemoteRequestDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post call.badRequest(context)
        val deviceId = call.parameters["id"].orEmpty()
        val known = deps.devices.list().any { it.id == deviceId }
        if (!known) return@post call.notFound(context)
        when (val outcome = deps.guests.demoteDevice(deviceId, body.name)) {
            is Outcome.Ok -> call.respond(checkNotNull(guestDto(outcome.value.id)))
            is Outcome.Failed -> if (body.name.isBlank()) call.badRequest(context) else call.notFound(context)
        }
    }
}
