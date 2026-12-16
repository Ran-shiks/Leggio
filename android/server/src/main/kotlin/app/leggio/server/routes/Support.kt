package app.leggio.server.routes

import app.leggio.core.model.Message
import app.leggio.core.model.Session
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.ErrorBody
import app.leggio.server.api.ErrorCodes
import app.leggio.server.api.ErrorDetail
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** Text of a domain message in the server's language (English until T5). */
internal fun ServerContext.text(message: Message): String = deps.messages.format(message)

internal fun ServerContext.text(key: String): String = text(Message(key))

internal suspend fun ApplicationCall.fail(
    status: HttpStatusCode,
    code: String,
    message: String,
) = respond(status, ErrorBody(ErrorDetail(code, message)))

internal suspend fun ApplicationCall.notFound(context: ServerContext) =
    fail(HttpStatusCode.NotFound, ErrorCodes.NOT_FOUND, context.text("error.not_found"))

internal suspend fun ApplicationCall.badRequest(
    context: ServerContext,
    message: String = context.text("error.bad_request"),
) = fail(HttpStatusCode.BadRequest, ErrorCodes.BAD_REQUEST, message)

/** Last resort of the request pipeline: bad bodies are 400, anything else is a 500 with a JSON body. */
suspend fun ApplicationCall.respondFailure(
    context: ServerContext,
    error: Throwable,
) {
    val bad = error is SerializationException || error is io.ktor.server.plugins.BadRequestException || error is IllegalArgumentException
    val status = if (bad) HttpStatusCode.BadRequest else HttpStatusCode.InternalServerError
    val code = if (bad) ErrorCodes.BAD_REQUEST else "internal_error"
    runCatching { fail(status, code, if (bad) context.text("error.bad_request") else (error.message ?: error.javaClass.simpleName)) }
}

/** The logged-in browser, or null after answering 401. Every authenticated request counts as activity. */
internal suspend fun ApplicationCall.requireSession(context: ServerContext): Session? {
    val session = sessionOrNull(context)
    if (session == null) {
        fail(HttpStatusCode.Unauthorized, ErrorCodes.UNAUTHORIZED, context.text("error.unauthorized"))
        return null
    }
    context.deps.idle.touch()
    return session
}

internal fun ApplicationCall.sessionOrNull(context: ServerContext): Session? =
    request.cookies[ApiPaths.SESSION_COOKIE]?.let { context.deps.access.session(it) }

/** The body as a JSON object, or null (after the caller answers 400) when it is not one. */
internal suspend fun ApplicationCall.receiveJsonObject(): JsonObject? =
    runCatching { ServerJson.parseToJsonElement(receiveText()).jsonObject }.getOrNull()

internal fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.double(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
