package app.leggio.server.routes

import app.leggio.core.service.IdleState
import app.leggio.server.LeggioServer
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.ErrorCodes
import app.leggio.server.testing.FakeClock
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.intercept
import io.ktor.server.routing.post
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.thread

/** `POST /__demo/connectivity` body and answer: `reachable = false` makes the phone "unreachable" for browsers. */
@Serializable
data class DemoConnectivityDto(
    val reachable: Boolean,
)

/** `GET /__demo/sync-requests`: one list of opIds per `POST /sync` request received since the last reset or clear. */
@Serializable
data class DemoSyncRequestsDto(
    val requests: List<List<String>>,
)

/** `POST /__demo/idle/advance` body: moves the demo clock forward and runs one idle check. */
@Serializable
data class DemoIdleAdvanceDto(
    val minutes: Long = 0,
    val seconds: Long = 0,
)

/** `state` is `active`, `warning` or `expired`; `secondsLeft` is null for `active`. `serverRunning` false once stopped by idle. */
@Serializable
data class DemoIdleDto(
    val state: String,
    val secondsLeft: Int?,
    val serverRunning: Boolean,
)

/** Header of the 503 answers while the demo phone is "unreachable". */
internal const val UNREACHABLE_HEADER = "X-Leggio-Unreachable"

/**
 * While `context.unreachable` is set (demo only), every `/api/v1` request is answered 503 `unavailable` with
 * [UNREACHABLE_HEADER]: the web client treats it like a network error. Installed before the authorisation check.
 */
internal fun Route.unreachableGate(context: ServerContext) {
    intercept(ApplicationCallPipeline.Plugins) {
        if (context.unreachable && call.request.path().startsWith(ApiPaths.BASE)) {
            call.response.header(UNREACHABLE_HEADER, "1")
            call.fail(HttpStatusCode.ServiceUnavailable, ErrorCodes.UNAVAILABLE, "phone not reachable")
            finish()
        }
    }
}

/**
 * T5 demo control routes (only with `--demo`; documented in `the design notes` "T5 hooks"). `POST /__demo/reset` also
 * makes the phone reachable again, clears the sync log and restarts the idle countdown (see `demoRoutes`).
 */
internal fun Route.demoT5Routes(context: ServerContext) {
    val d = ApiPaths.DEMO
    val deps = context.deps

    fun idleDto(): DemoIdleDto {
        val running = (context.lifecycle as? LeggioServer)?.isRunning ?: true
        return when (val state = deps.idle.check()) {
            IdleState.Active -> DemoIdleDto("active", null, running)
            is IdleState.Warning -> DemoIdleDto("warning", state.secondsLeft, running)
            IdleState.Expired -> DemoIdleDto("expired", 0, false)
        }
    }

    suspend fun RoutingContext.badDemoRequest() = call.badRequest(context)

    /** Switches the simulated reachability; going unreachable closes the open event sockets (1001). */
    post("$d/connectivity") {
        val body =
            runCatching { ServerJson.decodeFromString(DemoConnectivityDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post badDemoRequest()
        context.unreachable = !body.reachable
        if (!body.reachable) {
            context.sockets.toList().forEach { runCatching { it.close(CloseReason(CloseReason.Codes.GOING_AWAY, "unreachable")) } }
        }
        call.respond(body)
    }

    get("$d/sync-requests") { call.respond(DemoSyncRequestsDto(context.syncLog.all())) }
    post("$d/sync-requests/clear") {
        context.syncLog.clear()
        call.respond(JsonObject(emptyMap()))
    }

    post("$d/idle/advance") {
        val body =
            runCatching { ServerJson.decodeFromString(DemoIdleAdvanceDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post badDemoRequest()
        (deps.clock as? FakeClock)?.advanceMillis(body.minutes * MINUTE_MS + body.seconds * SECOND_MS)
        val state = idleDto()
        // The stop itself runs apart: it shuts the engine down, which must not wait for this very request.
        if (state.state == "expired") thread(isDaemon = true) { (context.lifecycle as? LeggioServer)?.checkIdleNow() }
        call.respond(state)
    }

    get("$d/idle") { call.respond(idleDto()) }

    post("$d/phone/keep-running") {
        deps.idle.keepRunning()
        call.respond(idleDto())
    }
}

private const val MINUTE_MS = 60_000L
private const val SECOND_MS = 1_000L
