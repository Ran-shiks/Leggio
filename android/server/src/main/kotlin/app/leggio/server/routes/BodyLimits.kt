package app.leggio.server.routes

import app.leggio.server.ServerContext
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.ErrorCodes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path

/** Largest body, in bytes, a route accepts; `null` means the route bounds its own body (upload, restore). */
internal object BodyLimits {
    const val JOIN = 4 * 1024L
    const val JSON = 1024L * 1024
    const val SYNC = 8L * 1024 * 1024
    const val COVER = 20L * 1024 * 1024

    fun forPath(path: String): Long? =
        when {
            path == ApiPaths.AUTH_JOIN -> JOIN
            path == ApiPaths.SYNC -> SYNC
            path == ApiPaths.BACKUP_RESTORE -> null
            path == ApiPaths.BOOKS -> null
            path.startsWith("${ApiPaths.BOOKS}/") && path.endsWith("/cover") -> COVER
            else -> JSON
        }
}

/**
 * Runs before routing and authorization: a body whose declared `Content-Length` exceeds the route's limit is
 * answered 413 `payload_too_large` without being read. A chunked body (no length to check) is refused on the
 * bounded routes, so no handler ever reads more than its limit.
 */
internal fun Application.installBodyLimits(context: ServerContext) {
    intercept(ApplicationCallPipeline.Plugins) {
        val request = call.request
        if (request.httpMethod == HttpMethod.Get || request.httpMethod == HttpMethod.Head) return@intercept
        val limit = BodyLimits.forPath(request.path()) ?: return@intercept
        val declared = request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        val chunked = request.headers[HttpHeaders.TransferEncoding] != null
        if ((declared != null && declared > limit) || (declared == null && chunked)) {
            call.fail(HttpStatusCode.PayloadTooLarge, ErrorCodes.PAYLOAD_TOO_LARGE, context.text("error.payload_too_large"))
            finish()
        }
    }
}
