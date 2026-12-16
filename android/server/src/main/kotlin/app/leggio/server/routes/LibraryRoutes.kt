package app.leggio.server.routes

import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Outcome
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Role
import app.leggio.core.model.Session
import app.leggio.core.model.UploadResult
import app.leggio.core.service.LibraryQuery
import app.leggio.core.service.SortOrder
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.BookDto
import app.leggio.server.api.BookPatchDto
import app.leggio.server.api.DeletionImpactDto
import app.leggio.server.api.DuplicateBody
import app.leggio.server.api.ErrorCodes
import app.leggio.server.api.ErrorDetail
import app.leggio.server.api.ProfileImpactDto
import app.leggio.server.api.ShelfCreateDto
import app.leggio.server.api.ShelfDto
import app.leggio.server.api.ShelfPatchDto
import app.leggio.server.api.toDto
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.InputStream
import java.net.URLEncoder

private const val BYTES_PER_MB = 1024L * 1024L
private const val COPY_BUFFER = 64 * 1024

internal fun ServerContext.bookDto(
    book: Book,
    session: Session,
): BookDto = book.toDto(deps.readingFor(session.profileId, session.deviceId).state(book.id), shelfIdsFor(book.id, session))

/** The shelves of a book that the profile may know about: all for the admin, only the shared ones for a guest. */
internal fun ServerContext.shelfIdsFor(
    bookId: String,
    session: Session,
): List<String> {
    val all = deps.shelfRepository.shelfIds(bookId)
    if (session.role == Role.OWNER) return all
    val visible =
        deps.visibility
            .visibleShelves(session.profileId)
            .map { it.id }
            .toSet()
    return all.filter { it in visible }
}

/** The book if this profile may see it; a book of another shelf and a missing book are indistinguishable (404). */
internal fun ServerContext.visibleBook(
    session: Session,
    bookId: String,
): Book? = if (deps.visibility.canSee(session.profileId, bookId)) deps.books.get(bookId) else null

internal fun Route.libraryRoutes(context: ServerContext) {
    val deps = context.deps

    get(ApiPaths.BOOKS) {
        val session = call.requireSession(context) ?: return@get
        val q = call.request.queryParameters
        val status = q["status"]?.let { wire -> ReadingStatus.entries.firstOrNull { it.name.equals(wire, ignoreCase = true) } }
        val sort =
            when (q["sort"]) {
                "title" -> SortOrder.TITLE
                "author" -> SortOrder.AUTHOR
                "date_added" -> SortOrder.DATE_ADDED
                else -> SortOrder.LAST_READ
            }
        val source = q["source"]?.lowercase()
        val seen =
            deps.visibility
                .visibleBooks(session.profileId)
                .map { it.id }
                .toSet()
        val entries = deps.library.query(LibraryQuery(q["q"].orEmpty(), status, q["shelf"]?.ifBlank { null }, sort), session.profileId)
        call.respond(
            entries
                .filter { it.book.id in seen }
                .filter {
                    source == null ||
                        it.book.source.name
                            .lowercase() == source
                }.map { it.book.toDto(it.state, context.shelfIdsFor(it.book.id, session)) },
        )
    }

    post(ApiPaths.BOOKS) {
        val session = call.requireSession(context) ?: return@post
        uploadBook(context, session)
    }

    get(ApiPaths.BOOK) {
        val session = call.requireSession(context) ?: return@get
        val book = context.visibleBook(session, call.parameters["id"].orEmpty()) ?: return@get call.notFound(context)
        call.respond(context.bookDto(book, session))
    }

    patch(ApiPaths.BOOK) {
        val session = call.requireSession(context) ?: return@patch
        val id = call.parameters["id"].orEmpty()
        val book = deps.books.get(id) ?: return@patch call.notFound(context)
        val patch =
            runCatching { ServerJson.decodeFromString(BookPatchDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@patch call.badRequest(context)
        if (patch.title != null || patch.author != null) {
            val outcome = deps.editor.changeDetails(id, patch.title ?: book.title, patch.author ?: book.author)
            if (outcome is Outcome.Failed) return@patch call.badRequest(context, context.text(outcome.message))
        }
        patch.shelfIds?.let { deps.shelves.setBookShelves(id, it) }
        deps.bus.publish(DomainEvent.LibraryChanged(session.profileId))
        call.respond(context.bookDto(checkNotNull(deps.books.get(id)), session))
    }

    delete(ApiPaths.BOOK) {
        val session = call.requireSession(context) ?: return@delete
        val id = call.parameters["id"].orEmpty()
        if (deps.books.get(id) == null) return@delete call.notFound(context)
        deps.guests.forgetBook(id)
        deps.deleter.delete(id)
        deps.bus.publish(DomainEvent.LibraryChanged(session.profileId))
        call.respond(HttpStatusCode.NoContent)
    }

    get(ApiPaths.BOOK_COVER) {
        val session = call.requireSession(context) ?: return@get
        val book = context.visibleBook(session, call.parameters["id"].orEmpty())
        val path = book?.coverPath
        if (path == null || !deps.files.exists(path)) return@get call.notFound(context)
        call.respondBytes(deps.files.open(path).use { it.readBytes() }, ContentType.Image.JPEG)
    }

    put(ApiPaths.BOOK_COVER) {
        val session = call.requireSession(context) ?: return@put
        val id = call.parameters["id"].orEmpty()
        if (deps.books.get(id) == null) return@put call.notFound(context)
        val bytes = call.receive<ByteArray>()
        if (bytes.isEmpty()) return@put call.badRequest(context)
        deps.editor.replaceCover(id, bytes)
        deps.bus.publish(DomainEvent.LibraryChanged(session.profileId))
        call.respond(HttpStatusCode.NoContent)
    }

    get(ApiPaths.BOOK_FILE) {
        val session = call.requireSession(context) ?: return@get
        val book = context.visibleBook(session, call.parameters["id"].orEmpty())
        if (book == null || !deps.files.exists(book.filePath)) return@get call.notFound(context)
        if (call.request.queryParameters["download"] == "1") {
            call.response.header(HttpHeaders.ContentDisposition, attachment(book))
        }
        call.respond(StoredFile(contentTypeOf(book), book.sizeBytes) { deps.files.open(book.filePath) })
    }

    get(ApiPaths.BOOK_DELETION_IMPACT) {
        val session = call.requireSession(context) ?: return@get
        val id = call.parameters["id"].orEmpty()
        if (deps.books.get(id) == null) return@get call.notFound(context)
        val impact = deps.annotationsFor(session.profileId, session.deviceId).deletionImpact(id)
        call.respond(
            DeletionImpactDto(
                impact.highlights,
                impact.notes,
                impact.perProfile.map { ProfileImpactDto(it.profileId, it.highlights, it.notes) },
            ),
        )
    }

    shelfRoutes(context)
}

private fun Route.shelfRoutes(context: ServerContext) {
    val deps = context.deps

    fun shelfDtos(): List<ShelfDto> = deps.shelves.list().map { it.toDto(deps.shelves.bookIds(it.id).size) }

    get(ApiPaths.SHELVES) {
        val session = call.requireSession(context) ?: return@get
        val seen =
            deps.visibility
                .visibleBooks(session.profileId)
                .map { it.id }
                .toSet()
        call.respond(
            deps.visibility
                .visibleShelves(session.profileId)
                .map { shelf -> shelf.toDto(deps.shelves.bookIds(shelf.id).count { it in seen }) },
        )
    }

    post(ApiPaths.SHELVES) {
        val session = call.requireSession(context) ?: return@post
        val body =
            runCatching { ServerJson.decodeFromString(ShelfCreateDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post call.badRequest(context)
        if (body.name.isBlank()) return@post call.badRequest(context)
        when (val outcome = deps.shelves.create(body.name)) {
            is Outcome.Failed -> call.fail(HttpStatusCode.Conflict, "shelf_exists", context.text(outcome.message))
            is Outcome.Ok -> {
                deps.bus.publish(DomainEvent.LibraryChanged(session.profileId))
                call.respond(HttpStatusCode.Created, outcome.value.toDto(0))
            }
        }
    }

    patch(ApiPaths.SHELF) {
        val session = call.requireSession(context) ?: return@patch
        val id = call.parameters["id"].orEmpty()
        if (deps.shelves.list().none { it.id == id }) return@patch call.notFound(context)
        val body =
            runCatching { ServerJson.decodeFromString(ShelfPatchDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@patch call.badRequest(context)
        body.name?.let {
            if (it.isBlank()) return@patch call.badRequest(context)
            val outcome = deps.shelves.rename(id, it)
            if (outcome is Outcome.Failed) return@patch call.fail(HttpStatusCode.Conflict, "shelf_exists", context.text(outcome.message))
        }
        body.sortOrder?.let { deps.shelves.move(id, it) }
        deps.bus.publish(DomainEvent.LibraryChanged(session.profileId))
        call.respond(shelfDtos().first { it.id == id })
    }

    delete(ApiPaths.SHELF) {
        val session = call.requireSession(context) ?: return@delete
        val id = call.parameters["id"].orEmpty()
        if (deps.shelves.list().none { it.id == id }) return@delete call.notFound(context)
        deps.guests.forgetShelf(id)
        deps.shelves.delete(id)
        deps.bus.publish(DomainEvent.LibraryChanged(session.profileId))
        call.respond(HttpStatusCode.NoContent)
    }
}

private fun contentTypeOf(book: Book): ContentType =
    when (book.format) {
        BookFormat.EPUB -> ContentType("application", "epub+zip")
        BookFormat.PDF -> ContentType.Application.Pdf
    }

/** `attachment; filename="Dracula.epub"` with an ASCII fallback and the UTF-8 form for other characters. */
private fun attachment(book: Book): String {
    val name = "${book.title.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").trim().ifEmpty { "book" }}.${book.format.name.lowercase()}"
    val ascii = name.map { if (it.code in 32..126 && it != '"') it else '_' }.joinToString("")
    val encoded = URLEncoder.encode(name, Charsets.UTF_8).replace("+", "%20")
    return if (ascii == name) "attachment; filename=\"$name\"" else "attachment; filename=\"$ascii\"; filename*=UTF-8''$encoded"
}

/** A stored file as a response body; the PartialContent plugin cuts the range out of [readFrom]. */
private class StoredFile(
    override val contentType: ContentType,
    override val contentLength: Long,
    private val open: () -> InputStream,
) : OutgoingContent.ReadChannelContent() {
    override fun readFrom(): ByteReadChannel = open().toByteReadChannel()

    override fun readFrom(range: LongRange): ByteReadChannel =
        CoroutineScope(Dispatchers.IO)
            .writer(autoFlush = true) {
                open().use { input ->
                    var toSkip = range.first
                    while (toSkip > 0) {
                        val skipped = input.skip(toSkip)
                        if (skipped <= 0) break
                        toSkip -= skipped
                    }
                    var left = range.last - range.first + 1
                    val buffer = ByteArray(COPY_BUFFER)
                    while (left > 0) {
                        val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                        if (n < 0) break
                        channel.writeFully(buffer, 0, n)
                        left -= n
                    }
                }
            }.channel
}

/** `POST /books`: the file is spooled to a temporary file (never held in memory), then handed to the upload service. */
private suspend fun io.ktor.server.routing.RoutingContext.uploadBook(
    context: ServerContext,
    session: Session,
) {
    val limit =
        context.deps.serverSettings
            .get()
            .maxUploadMb
            .toLong() * BYTES_PER_MB
    val temp = File.createTempFile("leggio-upload", ".tmp")
    try {
        var fileName: String? = null
        var shelfId: String? = null
        var total = 0L
        val multipart = runCatching { call.receiveMultipart() }.getOrNull() ?: return call.badRequest(context)
        multipart.forEachPart { part ->
            when {
                part is PartData.FileItem && part.name == "file" && fileName == null -> {
                    fileName = part.originalFileName?.substringAfterLast('/')?.substringAfterLast('\\')
                    temp.outputStream().use { out ->
                        part.provider().toInputStream().use { input ->
                            val buffer = ByteArray(COPY_BUFFER)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                // Past the limit the rest is only counted, so the size is real but the disk is spared.
                                if (total <= limit) out.write(buffer, 0, n)
                                total += n
                            }
                        }
                    }
                }
                part is PartData.FormItem && part.name == "shelfId" -> shelfId = part.value.ifBlank { null }
            }
            part.dispose()
        }
        val name = fileName?.ifBlank { null } ?: return call.badRequest(context)
        val ownShelf =
            shelfId?.takeIf { id ->
                context.deps.visibility
                    .visibleShelves(session.profileId)
                    .any { it.id == id }
            }
        val result = context.deps.upload.upload(name, total, { temp.inputStream() }, ownShelf, session.profileId)
        when (result) {
            is UploadResult.Created -> call.respond(HttpStatusCode.Created, context.bookDto(result.book, session))
            is UploadResult.Duplicate -> {
                // Never reveal id or title of a book the caller cannot see ("not visible = not found").
                val visible = context.deps.visibility.canSee(session.profileId, result.existing.id)
                call.respond(
                    HttpStatusCode.Conflict,
                    if (visible) {
                        DuplicateBody(
                            ErrorDetail(ErrorCodes.DUPLICATE, context.text(result.message)),
                            result.existing.id,
                            result.existing.title,
                        )
                    } else {
                        DuplicateBody(ErrorDetail(ErrorCodes.DUPLICATE, context.text("import.reason.duplicate")), "", "")
                    },
                )
            }
            is UploadResult.TooLarge -> call.fail(HttpStatusCode.PayloadTooLarge, ErrorCodes.TOO_LARGE, context.text(result.message))
            is UploadResult.UnsupportedFormat ->
                call.fail(HttpStatusCode.UnsupportedMediaType, ErrorCodes.UNSUPPORTED_FORMAT, context.text(result.message))
        }
    } finally {
        temp.delete()
    }
}
