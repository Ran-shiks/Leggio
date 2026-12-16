package app.leggio.server.routes

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Outcome
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Role
import app.leggio.core.model.Session
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.ColorLabelsDto
import app.leggio.server.api.ReaderSettingsDto
import app.leggio.server.api.StateDto
import app.leggio.server.api.StatePutDto
import app.leggio.server.api.annotationKind
import app.leggio.server.api.parseJsonOrEmpty
import app.leggio.server.api.toDto
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder

private val COLORS = 1..5

internal fun Route.readerRoutes(context: ServerContext) {
    stateRoutes(context)
    annotationRoutes(context)
    settingsRoutes(context)
}

private fun Route.stateRoutes(context: ServerContext) {
    val deps = context.deps

    get(ApiPaths.BOOK_STATE) {
        val session = call.requireSession(context) ?: return@get
        val bookId = call.parameters["id"].orEmpty()
        if (context.visibleBook(session, bookId) == null) return@get call.notFound(context)
        val state = deps.readingFor(session.profileId, session.deviceId).state(bookId)
        call.respond(
            StateDto(
                bookId,
                state?.locatorJson?.let { parseJsonOrEmpty(it) },
                state?.progression ?: 0.0,
                (state?.status ?: ReadingStatus.TO_READ).name.lowercase(),
            ),
        )
    }

    put(ApiPaths.BOOK_STATE) {
        val session = call.requireSession(context) ?: return@put
        val bookId = call.parameters["id"].orEmpty()
        if (context.visibleBook(session, bookId) == null) return@put call.notFound(context)
        val body =
            runCatching { ServerJson.decodeFromString(StatePutDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        if (body.progression !in 0.0..1.0) return@put call.badRequest(context)
        val status = body.status?.let { wire -> ReadingStatus.entries.firstOrNull { it.name.equals(wire, ignoreCase = true) } }
        if (body.status != null && status == null) return@put call.badRequest(context)
        val reading = deps.readingFor(session.profileId, session.deviceId)
        val locatorJson = body.locator.toString()
        var saved = reading.savePosition(bookId, locatorJson, body.progression)
        if (status != null) saved = reading.setStatus(bookId, status)
        deps.bus.publish(
            DomainEvent.StateChanged(
                session.profileId,
                bookId,
                locatorJson,
                body.progression,
                session.deviceId,
                deviceLabel(context, session),
            ),
        )
        call.respond(StateDto(bookId, body.locator, saved.progression, saved.status.name.lowercase()))
    }
}

private fun deviceLabel(
    context: ServerContext,
    session: Session,
): String =
    context.deps.devices
        .list()
        .firstOrNull { it.id == session.deviceId }
        ?.label
        .orEmpty()

private fun Route.annotationRoutes(context: ServerContext) {
    val deps = context.deps

    get(ApiPaths.BOOK_ANNOTATIONS) {
        val session = call.requireSession(context) ?: return@get
        val bookId = call.parameters["id"].orEmpty()
        if (context.visibleBook(session, bookId) == null) return@get call.notFound(context)
        val own = deps.annotationsFor(session.profileId, session.deviceId).list(bookId).map { it.toDto() }
        // The admin also gets the notes of the guests shown on this book, read-only.
        val shown =
            if (session.role == Role.OWNER) {
                deps.overlays.shownAnnotations(bookId).map {
                    it.annotation.toDto().copy(readOnly = true, profileId = it.annotation.profileId, profileName = it.guestName)
                }
            } else {
                emptyList()
            }
        call.respond(own + shown)
    }

    get(ApiPaths.BOOK_EXPORT) {
        val session = call.requireSession(context) ?: return@get
        val bookId = call.parameters["id"].orEmpty()
        if (context.visibleBook(session, bookId) == null) return@get call.notFound(context)
        val file = deps.exporter.export(bookId, session.profileId)
        val encoded = URLEncoder.encode(file.fileName, Charsets.UTF_8).replace("+", "%20")
        call.response.header(HttpHeaders.ContentDisposition, "attachment; filename*=UTF-8''$encoded")
        call.respondText(file.content, ContentType("text", "markdown").withCharset(Charsets.UTF_8))
    }

    post(ApiPaths.ANNOTATIONS) {
        val session = call.requireSession(context) ?: return@post
        val body = call.receiveJsonObject() ?: return@post call.badRequest(context)
        val bookId = body.string("bookId")
        if (bookId == null || context.visibleBook(session, bookId) == null) return@post call.badRequest(context)
        val wantedId = body.string("id").orEmpty()
        val service = deps.annotationsFor(session.profileId, session.deviceId)
        if (wantedId.isNotBlank() && service.isOfAnotherProfile(wantedId)) return@post call.notFound(context)
        val annotation = buildAnnotation(body, wantedId, null, bookId, session) ?: return@post call.badRequest(context)
        val saved = deps.annotationsFor(session.profileId, session.deviceId).save(annotation)
        deps.bus.publish(DomainEvent.AnnotationChanged(saved))
        call.respond(HttpStatusCode.Created, saved.toDto())
    }

    patch(ApiPaths.ANNOTATION) {
        val session = call.requireSession(context) ?: return@patch
        val id = call.parameters["id"].orEmpty()
        val body = call.receiveJsonObject() ?: return@patch call.badRequest(context)
        val existing = findAnnotation(context, session, id)
        if (existing == null && deps.annotationsFor(session.profileId, session.deviceId).isOfAnotherProfile(id)) {
            return@patch call.notFound(context)
        }
        val bookId = existing?.bookId ?: body.string("bookId")
        if (bookId == null || context.visibleBook(session, bookId) == null) return@patch call.notFound(context)
        val annotation = buildAnnotation(body, id, existing, bookId, session) ?: return@patch call.badRequest(context)
        val saved = deps.annotationsFor(session.profileId, session.deviceId).save(annotation)
        deps.bus.publish(DomainEvent.AnnotationChanged(saved))
        call.respond(saved.toDto())
    }

    delete(ApiPaths.ANNOTATION) {
        val session = call.requireSession(context) ?: return@delete
        val existing = findAnnotation(context, session, call.parameters["id"].orEmpty()) ?: return@delete call.notFound(context)
        deps.annotationsFor(session.profileId, session.deviceId).delete(existing.id)
        deps.bus.publish(DomainEvent.AnnotationDeleted(existing.id, existing.bookId, session.profileId))
        call.respond(HttpStatusCode.NoContent)
    }
}

/** The profile's live annotation with this id; annotations are looked up book by book (one reader, a few books). */
private fun findAnnotation(
    context: ServerContext,
    session: Session,
    id: String,
): Annotation? {
    if (id.isBlank()) return null
    val service = context.deps.annotationsFor(session.profileId, session.deviceId)
    return context.deps.visibility
        .visibleBooks(session.profileId)
        .firstNotNullOfOrNull { book -> service.list(book.id).firstOrNull { it.id == id } }
}

/** Merges a request body over the stored annotation. Null means the body is not a valid annotation. */
private fun buildAnnotation(
    body: JsonObject,
    id: String,
    existing: Annotation?,
    bookId: String,
    session: Session,
): Annotation? {
    val kind = (if (body.containsKey("kind")) annotationKind(body.string("kind")) else existing?.kind) ?: return null
    val color = if (body.containsKey("color")) body.int("color") else existing?.color
    if (kind == AnnotationKind.HIGHLIGHT && color !in COLORS) return null
    val locatorJson = body["locator"]?.takeIf { it !is JsonNull }?.toString() ?: existing?.locatorJson ?: return null

    fun text(name: String): String? =
        when (val value = body[name]) {
            null -> existing?.let { if (name == "quote") it.quote else it.note }
            is JsonPrimitive -> if (value is JsonNull) null else value.content
            else -> null
        }
    return Annotation(
        id = id,
        bookId = bookId,
        profileId = session.profileId,
        kind = kind,
        color = color,
        locatorJson = locatorJson,
        quote = text("quote"),
        note = text("note")?.ifBlank { null },
        createdAt = existing?.createdAt ?: 0,
        updatedAt = 0,
        deletedAt = null,
        updatedByDeviceId = session.deviceId,
    )
}

private fun Route.settingsRoutes(context: ServerContext) {
    val deps = context.deps

    get(ApiPaths.SETTINGS_READER) {
        val session = call.requireSession(context) ?: return@get
        call.respond(ReaderSettingsDto(deps.readerSettings.get(session.deviceId)?.let { parseJsonOrEmpty(it) }))
    }

    put(ApiPaths.SETTINGS_READER) {
        val session = call.requireSession(context) ?: return@put
        val body = call.receiveJsonObject() ?: return@put call.badRequest(context)
        val settings = body["settings"] ?: body
        if (settings !is JsonObject) return@put call.badRequest(context)
        deps.readerSettings.save(session.deviceId, settings.toString())
        call.respond(ReaderSettingsDto(settings))
    }

    get(ApiPaths.COLOR_LABELS) {
        val session = call.requireSession(context) ?: return@get
        call.respond(colorLabels(context, session))
    }

    put(ApiPaths.COLOR_LABELS) {
        val session = call.requireSession(context) ?: return@put
        val body =
            runCatching { ServerJson.decodeFromString(ColorLabelsDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@put call.badRequest(context)
        for ((key, name) in body.colors) {
            val color = key.toIntOrNull()
            if (color == null || color !in COLORS) return@put call.badRequest(context)
            val outcome = deps.colorLabels.rename(color, name, session.profileId)
            if (outcome is Outcome.Failed) return@put call.badRequest(context, context.text(outcome.message))
        }
        call.respond(colorLabels(context, session))
    }
}

/** The profile's own colour names; a colour it never named shows the default name. */
private fun colorLabels(
    context: ServerContext,
    session: Session,
) = ColorLabelsDto(
    (DEFAULT_COLOR_NAMES + context.deps.colorLabels.names(session.profileId)).mapKeys { it.key.toString() },
)

private val DEFAULT_COLOR_NAMES = mapOf(1 to "Yellow", 2 to "Green", 3 to "Blue", 4 to "Pink", 5 to "Orange")
