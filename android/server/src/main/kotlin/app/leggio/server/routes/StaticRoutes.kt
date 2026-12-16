package app.leggio.server.routes

import app.leggio.server.ServerContext
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.defaultForFile
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import java.io.File

/** `/` -> `<webRoot>/library/dist`, `/reader/` -> `<webRoot>/reader/dist`. */
internal fun Route.staticRoutes(context: ServerContext) {
    get("/") { serve(context, "") }
    get("/{path...}") {
        serve(
            context,
            call.parameters
                .getAll("path")
                .orEmpty()
                .joinToString("/"),
        )
    }
}

private suspend fun RoutingContext.serve(
    context: ServerContext,
    path: String,
) {
    val webRoot = context.config.webRoot ?: return call.notFound(context)
    if (path == "reader") return call.respondRedirect("/reader/")
    val (base, relative) =
        if (path.startsWith("reader/")) {
            File(webRoot, "reader/dist") to path.removePrefix("reader/")
        } else {
            File(webRoot, "library/dist") to path
        }
    val file = File(base, relative.ifEmpty { "index.html" }.let { if (it.endsWith("/")) it + "index.html" else it })
    val inside = runCatching { file.canonicalPath.startsWith(base.canonicalPath + File.separator) }.getOrDefault(false)
    if (!inside || !file.isFile) return call.fail(HttpStatusCode.NotFound, "not_found", context.text("error.not_found"))
    call.respond(LocalFileContent(file, ContentType.defaultForFile(file)))
}
