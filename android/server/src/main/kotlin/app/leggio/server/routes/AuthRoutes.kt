package app.leggio.server.routes

import app.leggio.core.model.AccessError
import app.leggio.core.model.JoinAttempt
import app.leggio.core.model.JoinResult
import app.leggio.core.model.RequestPoll
import app.leggio.core.model.Session
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.DeviceDto
import app.leggio.server.api.JoinOkDto
import app.leggio.server.api.JoinPendingDto
import app.leggio.server.api.JoinRequestDto
import app.leggio.server.api.MeDto
import app.leggio.server.api.PermissionsDto
import app.leggio.server.api.ProfileDto
import app.leggio.server.api.RequestStatusDto
import app.leggio.server.api.toDto
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

internal fun Route.authRoutes(context: ServerContext) {
    val access = context.deps.access

    post(ApiPaths.AUTH_JOIN) {
        val body =
            runCatching { ServerJson.decodeFromString(JoinRequestDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post call.badRequest(context)
        val attempt = JoinAttempt(body.code, body.label, body.name, body.deviceId, body.deviceSecret)
        when (val result = access.join(attempt, context.config.remoteAddress(call))) {
            is JoinResult.Entered -> {
                call.setSessionCookie(result.session.token)
                call.respond(JoinOkDto(me = meDto(context, result.session)))
            }
            is JoinResult.Waiting ->
                call.respond(
                    HttpStatusCode.Accepted,
                    JoinPendingDto(
                        requestId = result.requestId,
                        deviceId = result.deviceId,
                        deviceSecret = result.deviceSecret,
                        message = context.text("access.waiting"),
                    ),
                )
            is JoinResult.Refused -> call.fail(statusOf(result.error), result.error.httpCode, context.text(result.message))
        }
    }

    get(ApiPaths.AUTH_REQUEST) {
        val id = call.parameters["id"].orEmpty()
        when (val poll = access.poll(id, context.config.remoteAddress(call))) {
            RequestPoll.Pending -> call.respond(RequestStatusDto("pending"))
            is RequestPoll.Approved -> {
                call.setSessionCookie(poll.session.token)
                call.respond(RequestStatusDto("approved", me = meDto(context, poll.session)))
            }
            is RequestPoll.Rejected -> call.respond(RequestStatusDto("rejected", context.text(poll.message)))
            is RequestPoll.Expired -> call.respond(RequestStatusDto("expired", context.text(poll.message)))
            is RequestPoll.Refused -> call.fail(statusOf(poll.error), poll.error.httpCode, context.text(poll.message))
        }
    }

    post(ApiPaths.AUTH_LOGOUT) {
        call.request.cookies[ApiPaths.SESSION_COOKIE]?.let { access.logout(it) }
        call.response.header(
            HttpHeaders.SetCookie,
            "${ApiPaths.SESSION_COOKIE}=; $COOKIE_ATTRIBUTES; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT",
        )
        call.respond(HttpStatusCode.NoContent)
    }

    get(ApiPaths.ME) {
        val session = call.requireSession(context) ?: return@get
        call.respond(meDto(context, session))
    }
}

private fun statusOf(error: AccessError): HttpStatusCode =
    when (error) {
        AccessError.WRONG_CODE -> HttpStatusCode.Unauthorized
        AccessError.TOO_MANY_ATTEMPTS -> HttpStatusCode.TooManyRequests
        AccessError.TOO_MANY_DEVICES -> HttpStatusCode.ServiceUnavailable
        AccessError.REVOKED -> HttpStatusCode.Forbidden
        AccessError.NOT_FOUND -> HttpStatusCode.NotFound
        AccessError.REQUEST_REJECTED, AccessError.REQUEST_EXPIRED -> HttpStatusCode.BadRequest
    }

/** `leggio_session`: HttpOnly, SameSite=Strict, not Secure (the server speaks HTTP). Written by hand: no `$x-enc` extras. */
private fun ApplicationCall.setSessionCookie(token: String) =
    response.header(HttpHeaders.SetCookie, "${ApiPaths.SESSION_COOKIE}=$token; $COOKIE_ATTRIBUTES")

private const val COOKIE_ATTRIBUTES = "Path=/; HttpOnly; SameSite=Strict"

internal fun meDto(
    context: ServerContext,
    session: Session,
): MeDto {
    val device =
        context.deps.devices
            .list()
            .firstOrNull { it.id == session.deviceId }
            ?.toDto()
            ?: DeviceDto(session.deviceId, "", session.profileId, session.role.name.lowercase(), "approved", session.createdAt, null, true)
    val profile = context.deps.guests.profileOf(session.profileId)
    val role = (profile?.role ?: session.role).name.lowercase()
    return MeDto(
        profile = ProfileDto(session.profileId, profile?.name ?: OWNER_NAME, role),
        role = role,
        permissions = PermissionsDto(canDownload = profile?.canDownload ?: true, canUpload = profile?.canUpload ?: true),
        device = device,
    )
}

private const val OWNER_NAME = "Io"
