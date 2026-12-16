package app.leggio.ui.reader

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.BookFormat
import app.leggio.core.model.ReadingState
import app.leggio.core.port.BookRepository
import app.leggio.core.service.AnnotationService
import app.leggio.core.service.ColorLabelService
import app.leggio.core.service.LOCAL_DEVICE_ID
import app.leggio.core.service.ReaderSettingsService
import app.leggio.core.service.ReadingService

/**
 * JSON seam: values are plain Kotlin (`Map<String, Any?>`, `List<Any?>`, String, Number, Boolean, null).
 * The Android implementation is [OrgJson]; a JVM test can supply its own.
 */
interface BridgeJson {
    /** Parses [text] to plain values, or throws. */
    fun parse(text: String): Any?

    /** Serialises plain values (maps keep insertion order). */
    fun stringify(value: Any?): String
}

/**
 * Pure-Kotlin dispatcher of the AndroidHost protocol (web/reader/PROTOCOL.md). [handle] takes the request JSON
 * and returns the reply JSON, or null when the request is not even a JSON object. Blocking: call off the main thread.
 */
class BridgeDispatcher(
    private val json: BridgeJson,
    private val openBookId: String,
    private val books: BookRepository,
    private val reading: ReadingService,
    private val annotations: AnnotationService,
    private val colorLabels: ColorLabelService,
    private val readerSettings: ReaderSettingsService,
    private val fileUrlOf: (String) -> String = { "$READER_ORIGIN/books/$it" },
) {
    fun handle(request: String): String? {
        val req = runCatching { json.parse(request) }.getOrNull().asObject() ?: return null
        val id = (req["id"] as? Number)?.toLong() ?: -1L
        val reply =
            try {
                val payload = req["payload"].asObject() ?: emptyMap()
                mapOf("id" to id, "ok" to true, "payload" to dispatch(req["type"] as? String ?: "", payload))
            } catch (e: Exception) {
                mapOf("id" to id, "ok" to false, "payload" to mapOf("message" to (e.message ?: e.javaClass.simpleName)))
            }
        return json.stringify(reply)
    }

    private fun dispatch(
        type: String,
        payload: Map<String, Any?>,
    ): Any? =
        when (type) {
            "book.get" -> bookInfo(payload.str("bookId"))
            "state.get" -> reading.state(payload.str("bookId"))?.let(::stateJson)
            "state.save" -> {
                requireOpenBook(payload.str("bookId"))
                val progression = (payload["progression"] as? Number)?.toDouble() ?: Double.NaN
                require(progression.isFinite() && progression in 0.0..1.0) { "invalid progression" }
                reading.savePosition(openBookId, locatorString(payload["locator"]), progression)
                null
            }
            "annotation.list" -> {
                requireOpenBook(payload.str("bookId"))
                annotations.list(openBookId).filter { it.deletedAt == null }.map(::annotationJson)
            }
            "annotation.upsert" -> annotationJson(annotations.save(parseAnnotation(payload["annotation"])))
            "annotation.delete" -> {
                val annotationId = payload.str("annotationId")
                require(annotationId.isNotBlank()) { "invalid annotationId" }
                annotations.delete(annotationId)
                null
            }
            "colors.get" -> {
                val names = colorLabels.names()
                (1..COLORS).associate { it.toString() to (names[it]?.takeIf(String::isNotBlank) ?: DEFAULT_COLORS[it - 1]) }
            }
            "settings.get" -> readerSettings.get(LOCAL_DEVICE_ID)?.let { runCatching { json.parse(it) }.getOrNull() }
            "settings.save" -> {
                val settings = payload["settings"].asObject()
                require(settings != null) { "invalid settings" }
                readerSettings.save(LOCAL_DEVICE_ID, json.stringify(settings))
                null
            }
            else -> error("unknown message type: $type")
        }

    private fun requireOpenBook(bookId: String) = require(bookId == openBookId) { "wrong book" }

    private fun locatorString(value: Any?): String {
        val locator = value.asObject()
        require(locator != null && (locator["v"] as? Number)?.toInt() == 1) { "invalid locator" }
        return json.stringify(locator)
    }

    private fun parseAnnotation(value: Any?): Annotation {
        val a = value.asObject()
        require(a != null) { "invalid annotation" }
        val id = a.str("id")
        require(id.isNotBlank()) { "invalid id" }
        requireOpenBook(a.str("bookId"))
        val kind =
            when (a["kind"]) {
                "highlight" -> AnnotationKind.HIGHLIGHT
                "bookmark" -> AnnotationKind.BOOKMARK
                else -> throw IllegalArgumentException("invalid kind")
            }
        val color = (a["color"] as? Number)?.toInt()
        if (kind == AnnotationKind.HIGHLIGHT) require(color != null && color in 1..COLORS) { "invalid color" }
        val highlight = kind == AnnotationKind.HIGHLIGHT
        return Annotation(
            id = id,
            bookId = openBookId,
            profileId = "",
            kind = kind,
            color = if (highlight) color else null,
            locatorJson = locatorString(a["locator"]),
            quote = if (highlight) a["quote"] as? String else null,
            note = a["note"] as? String,
            createdAt = (a["createdAt"] as? Number)?.toLong() ?: 0L,
            updatedAt = 0L,
            deletedAt = null,
            updatedByDeviceId = "",
        )
    }

    private fun annotationJson(a: Annotation): Map<String, Any?> =
        linkedMapOf(
            "id" to a.id,
            "bookId" to a.bookId,
            "kind" to a.kind.name.lowercase(),
            "color" to a.color,
            "locator" to json.parse(a.locatorJson),
            "quote" to a.quote,
            "note" to a.note,
            "createdAt" to a.createdAt,
            "updatedAt" to a.updatedAt,
            "deletedAt" to a.deletedAt,
        )

    private fun bookInfo(bookId: String): Map<String, Any?> {
        val book = books.get(bookId) ?: error("book not found: $bookId")
        return linkedMapOf(
            "id" to book.id,
            "format" to if (book.format == BookFormat.PDF) "pdf" else "epub",
            "title" to book.title,
            "author" to book.author,
            "fileUrl" to fileUrlOf(book.id),
            "hasText" to book.hasText,
        )
    }

    private fun stateJson(state: ReadingState): Map<String, Any?> =
        linkedMapOf(
            "bookId" to state.bookId,
            "locator" to state.locatorJson?.let { json.parse(it) },
            "progression" to state.progression,
            "status" to state.status.name.lowercase(),
        )

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asObject(): Map<String, Any?>? = this as? Map<String, Any?>

    private fun Map<String, Any?>.str(key: String): String = this[key] as? String ?: ""

    private companion object {
        const val COLORS = 5
        val DEFAULT_COLORS = listOf("Yellow", "Green", "Blue", "Pink", "Orange")
    }
}
