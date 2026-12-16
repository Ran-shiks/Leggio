package app.leggio.server.routes

import app.leggio.server.ServerContext
import app.leggio.server.api.ApiPaths
import io.ktor.server.application.Application
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

/**
 * The route table: every endpoint of DESIGN.md. T4 added `/profiles`, `/profiles/{id}/shelves`, `/books/{id}/overlays`
 * and `POST /devices/{id}/demote` (`GuestRoutes.kt`); T5 added `POST /sync`, `GET /backup`, `POST /backup/restore`
 * (`SyncBackupRoutes.kt`).
 *
 * There is deliberately NO route that approves, rejects or promotes a device (US-3.04): such a request is 404.
 * A missing session answers 401 `unauthorized`.
 */
fun Application.mountRoutes(context: ServerContext) {
    routing {
        unreachableGate(context)
        authorizeAll(context)
        authRoutes(context)
        libraryRoutes(context)
        readerRoutes(context)
        adminRoutes(context)
        guestRoutes(context)
        syncBackupRoutes(context)
        eventsRoute(context)
        // Any other path under /api/v1 is a JSON 404; it must come before the static catch-all.
        route("${ApiPaths.BASE}/{path...}") { handle { call.notFound(context) } }
        if (context.config.demo) demoRoutes(context)
        staticRoutes(context)
    }
}
