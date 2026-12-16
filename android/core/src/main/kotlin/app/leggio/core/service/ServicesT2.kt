package app.leggio.core.service

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.BookFormat
import app.leggio.core.model.DeletionImpact
import app.leggio.core.model.ExportedFile
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.model.ProfileImpact
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.ColorLabelRepository
import app.leggio.core.port.DeviceSettingsRepository
import app.leggio.core.port.IdGenerator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AnnotationService(
    private val annotations: AnnotationRepository,
    private val clock: Clock,
    private val ids: IdGenerator,
    private val currentProfileId: String = OWNER_PROFILE_ID,
    private val currentDeviceId: String = LOCAL_DEVICE_ID,
) {
    /** Annotations of the current profile for a book, not deleted. */
    fun list(bookId: String): List<Annotation> = annotations.list(bookId, currentProfileId)

    /** Creates (blank id) or updates; stamps profile, device, createdAt/updatedAt. A colour is required for highlights only. */
    fun save(annotation: Annotation): Annotation {
        val now = clock.now()
        val existing = if (annotation.id.isBlank()) null else annotations.get(annotation.id)
        val saved =
            annotation.copy(
                id = annotation.id.ifBlank { ids.newId() },
                profileId = currentProfileId,
                color = if (annotation.kind == AnnotationKind.HIGHLIGHT) annotation.color else null,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                updatedByDeviceId = currentDeviceId,
            )
        annotations.upsert(saved)
        return saved
    }

    /** True when an annotation with this id exists and belongs to another profile (it must never be touched). */
    fun isOfAnotherProfile(annotationId: String): Boolean = annotations.get(annotationId)?.let { it.profileId != currentProfileId } ?: false

    /** Logical deletion: sets `deletedAt`. */
    fun delete(annotationId: String) {
        val existing = annotations.get(annotationId) ?: return
        if (existing.deletedAt != null) return
        val now = clock.now()
        annotations.upsert(existing.copy(deletedAt = now, updatedAt = now, updatedByDeviceId = currentDeviceId))
    }

    /** How many highlights and notes deleting the book would remove, per profile (US-2.10). */
    fun deletionImpact(bookId: String): DeletionImpact {
        val highlights =
            annotations
                .listAllProfiles(bookId)
                .filter { it.deletedAt == null && it.kind == AnnotationKind.HIGHLIGHT }
        return DeletionImpact(
            highlights.groupBy { it.profileId }.map { (profile, rows) ->
                ProfileImpact(profile, rows.size, rows.count { !it.note.isNullOrBlank() })
            },
        )
    }
}

class ColorLabelService(
    private val labels: ColorLabelRepository,
    private val currentProfileId: String = OWNER_PROFILE_ID,
) {
    /** Names of the colours 1..5 for the current profile. */
    fun names(profileId: String = currentProfileId): Map<Int, String> =
        (1..COLOR_COUNT).mapNotNull { color -> labels.get(profileId, color)?.let { color to it } }.toMap()

    /** Renames a colour; an empty name is refused with message key `color.name.empty`. */
    fun rename(
        color: Int,
        name: String,
        profileId: String = currentProfileId,
    ): Outcome<String> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Outcome.Failed(Message("color.name.empty"))
        labels.put(profileId, color, trimmed)
        return Outcome.Ok(trimmed)
    }
}

class MarkdownExporter(
    private val books: BookRepository,
    private val annotations: AnnotationRepository,
    private val labels: ColorLabelRepository,
    private val currentProfileId: String = OWNER_PROFILE_ID,
) {
    /**
     * Markdown of the current profile's annotations of a book, in reading order, with the exact layout of US-2.06.
     * File name: "<title> - annotations.md". Deleted annotations are not exported.
     */
    fun export(
        bookId: String,
        profileId: String = currentProfileId,
    ): ExportedFile {
        val book = checkNotNull(books.get(bookId)) { "unknown book $bookId" }
        val items =
            annotations
                .list(bookId, profileId)
                .map { it to parse(it.locatorJson) }
                .sortedBy { (_, locator) -> locator["progression"]?.jsonPrimitive?.doubleOrNull ?: 0.0 }
        val out = StringBuilder("# ${book.title}\n${book.author}\n")
        var lastChapter: String? = null
        for ((annotation, locator) in items) {
            val chapter = locator["chapter"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            if (chapter != null && chapter != lastChapter) out.append("\n## ").append(chapter).append('\n')
            if (chapter != null) lastChapter = chapter
            val where = place(book.format, locator)
            if (annotation.kind == AnnotationKind.BOOKMARK) {
                out.append("\nBookmark · ").append(where).append('\n')
            } else {
                val quote =
                    annotation.quote ?: locator["quote"]
                        ?.jsonObject
                        ?.get("exact")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        .orEmpty()
                out.append('\n').append(quote.lines().joinToString("\n") { "> $it" }).append('\n')
                val colorName = annotation.color?.let { labels.get(profileId, it) }
                out.append('\n').append(listOfNotNull(colorName, where).joinToString(" · ")).append('\n')
                if (!annotation.note.isNullOrBlank()) out.append("\nNote: ").append(annotation.note).append('\n')
            }
        }
        return ExportedFile("${book.title} - annotations.md", out.toString())
    }

    private fun parse(json: String): JsonObject =
        runCatching { Json.parseToJsonElement(json).jsonObject }.getOrDefault(JsonObject(emptyMap()))

    private fun place(
        format: BookFormat,
        locator: JsonObject,
    ): String {
        val page = (locator["pdf"] as? JsonObject)?.get("page")?.jsonPrimitive?.intOrNull
        if (format == BookFormat.PDF && page != null) return "Page $page"
        val progression = locator["progression"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        return "${Math.round(progression * PERCENT)}%"
    }
}

/** Reader settings JSON per device; settings of one device never affect another (US-2.09). */
class ReaderSettingsService(
    private val settings: DeviceSettingsRepository,
) {
    fun get(deviceId: String): String? = settings.get(deviceId)

    fun save(
        deviceId: String,
        settingsJson: String,
    ) = settings.put(deviceId, settingsJson)
}

private const val COLOR_COUNT = 5
private const val PERCENT = 100
