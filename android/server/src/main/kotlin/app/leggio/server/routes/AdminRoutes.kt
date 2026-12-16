package app.leggio.server.routes

import app.leggio.core.model.Outcome
import app.leggio.core.model.StopReason
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.DevicesDto
import app.leggio.server.api.ServerSettingsDto
import app.leggio.server.api.StopAcceptedDto
import app.leggio.server.api.toDto
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.thread

internal fun Route.adminRoutes(context: ServerContext) {
    val deps = context.deps

    get(ApiPaths.DEVICES) {
        call.requireSession(context) ?: return@get
        call.respond(DevicesDto(deps.devices.list().map { it.toDto() }))
    }

    post(ApiPaths.DEVICE_REVOKE) {
        call.requireSession(context) ?: return@post
        when (deps.devices.revoke(call.parameters["id"].orEmpty())) {
            is Outcome.Ok -> call.respond(HttpStatusCode.OK, JsonObject(emptyMap()))
            is Outcome.Failed -> call.notFound(context)
        }
    }

    get(ApiPaths.SETTINGS_SERVER) {
        call.requireSession(context) ?: return@get
        call.respond(deps.serverSettings.get().toDto())
    }

    put(ApiPaths.SETTINGS_SERVER) {
        call.requireSession(context) ?: return@put
        val body =
            runCatching { ServerJson.decodeFromString(ServerSettingsDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        val wanted =
            deps.serverSettings.get().copy(
                port = body.port,
                idleTimeoutMin = body.idleTimeoutMin,
                maxClients = body.maxClients,
                maxUploadMb = body.maxUploadMb,
                backupReminderDays = body.backupReminderDays,
            )
        when (val outcome = deps.serverSettings.update(wanted)) {
            is Outcome.Ok -> call.respond(outcome.value.toDto())
            is Outcome.Failed -> call.badRequest(context, context.text(outcome.message))
        }
    }

    post(ApiPaths.SERVER_STOP) {
        call.requireSession(context) ?: return@post
        call.respond(HttpStatusCode.Accepted, StopAcceptedDto())
        // Off the request: stopping closes the engine this handler runs in.
        thread(isDaemon = true, name = "leggio-stop") {
            context.lifecycle.stop(StopReason.STOP)
            deps.onStopRequested(StopReason.STOP)
        }
    }
}
