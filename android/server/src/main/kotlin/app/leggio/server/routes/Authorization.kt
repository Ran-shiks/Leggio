package app.leggio.server.routes

import app.leggio.server.ServerContext
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.ErrorCodes
import app.leggio.server.security.AuthorizationPolicy
import app.leggio.server.security.Decision
import app.leggio.server.security.Principal
import app.leggio.server.security.RegisteredRoute
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.routing.HttpHeaderRouteSelector
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.RoutingPipelineCall
import io.ktor.server.routing.intercept

/**
 * THE authorisation check (T4 "Verify first" 1): one interceptor over every route, asking [AuthorizationPolicy].
 * 401 without a valid session, 403 when the rule says no, default deny when a route has no rule. Handlers only
 * apply data-dependent visibility ("not found").
 */
internal fun Route.authorizeAll(context: ServerContext) {
    intercept(ApplicationCallPipeline.Plugins) {
        val call = call
        val path = (call as? RoutingPipelineCall)?.route?.let { templateOf(it.toString()) } ?: return@intercept
        if (!path.startsWith(ApiPaths.BASE)) return@intercept
        val method =
            call.request.local.method.value
                .let { if (it == "HEAD") "GET" else it }
        val download = call.request.queryParameters["download"] == "1"
        val session = call.sessionOrNull(context)
        val principal =
            session?.let { s ->
                context.deps.guests
                    .profileOf(s.profileId)
                    ?.let { Principal(it.role, it.canDownload, it.canUpload) }
            }
        if (principal != null) context.deps.idle.touch()
        when (AuthorizationPolicy.decide(method, path, principal, download)) {
            Decision.Allow -> Unit
            Decision.Unauthorized -> {
                call.fail(HttpStatusCode.Unauthorized, ErrorCodes.UNAUTHORIZED, context.text("error.unauthorized"))
                finish()
            }
            Decision.Forbidden -> {
                call.fail(HttpStatusCode.Forbidden, ErrorCodes.FORBIDDEN, context.text("error.forbidden"))
                finish()
            }
        }
    }
}

/** `/api/v1/books/{id}/(method:GET)` -> `/api/v1/books/{id}`: the path template without method and header selectors (Ktor prints a tailcard as `{...}`). */
internal fun templateOf(routeText: String): String =
    routeText
        .split('/')
        .filter { !it.startsWith("(") }
        .joinToString("/")
        .ifEmpty { "/" }
        .replace("{...}", "{path...}")

private val ALL_METHODS = listOf("GET", "POST", "PUT", "PATCH", "DELETE")

/**
 * Every route of the live routing tree as method plus path template (WebSocket included, listed as GET). A node
 * with a handler and no method selector answers every method (the JSON 404 catch-all).
 */
fun listRoutes(root: Route): List<RegisteredRoute> {
    val found = linkedSetOf<RegisteredRoute>()

    fun walk(
        node: Route,
        method: String?,
    ) {
        // The WebSocket route is a GET behind header selectors (Connection / Upgrade).
        val own =
            (node.selector as? HttpMethodRouteSelector)?.method?.value ?: method
                ?: "GET".takeIf { node.selector is HttpHeaderRouteSelector }
        if ((node as? RoutingNode)?.hasHandler() == true) {
            val path = templateOf(node.toString())
            (own?.let { listOf(it) } ?: ALL_METHODS).forEach { found += RegisteredRoute(it, path) }
        }
        node.children.forEach { walk(it, own) }
    }
    walk(root, null)
    return found.toList()
}
