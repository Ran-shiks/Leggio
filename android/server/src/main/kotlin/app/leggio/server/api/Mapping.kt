package app.leggio.server.api

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Book
import app.leggio.core.model.DeviceInfo
import app.leggio.core.model.GuestInfo
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ServerSettings
import app.leggio.core.model.Shelf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Conversions between the domain and the DTOs of [Dto.kt]. */

fun Book.toDto(
    state: ReadingState?,
    shelfIds: List<String>,
): BookDto =
    BookDto(
        id = id,
        format = format.name.lowercase(),
        title = title,
        author = author,
        fileUrl = "${ApiPaths.BASE}/books/$id/file",
        coverUrl = coverPath?.let { "${ApiPaths.BASE}/books/$id/cover" },
        hasText = hasText,
        sizeBytes = sizeBytes,
        source = source.name.lowercase(),
        addedAt = addedAt,
        shelfIds = shelfIds,
        progression = state?.progression,
        status = state?.status?.name?.lowercase(),
        lastOpenedAt = state?.lastOpenedAt,
    )

fun Shelf.toDto(bookCount: Int): ShelfDto = ShelfDto(id, name, sortOrder, bookCount)

fun DeviceInfo.toDto(): DeviceDto =
    DeviceDto(
        id = id,
        label = label,
        profileId = profileId,
        role = role.name.lowercase(),
        status = status.name.lowercase(),
        createdAt = createdAt,
        lastSeenAt = lastSeenAt,
        connected = connected,
    )

fun ServerSettings.toDto(): ServerSettingsDto = ServerSettingsDto(port, idleTimeoutMin, maxClients, maxUploadMb, backupReminderDays)

/** Parses stored locator JSON; an unreadable value becomes an empty object so the DTO stays valid. */
fun parseJsonOrEmpty(text: String?): JsonElement =
    text?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() } ?: JsonObject(emptyMap())

fun Annotation.toDto(): AnnotationDto =
    AnnotationDto(
        id = id,
        bookId = bookId,
        kind = kind.name.lowercase(),
        color = color,
        locator = parseJsonOrEmpty(locatorJson),
        quote = quote,
        note = note,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )

fun annotationKind(wire: String?): AnnotationKind? =
    when (wire?.lowercase()) {
        "highlight" -> AnnotationKind.HIGHLIGHT
        "bookmark" -> AnnotationKind.BOOKMARK
        else -> null
    }

fun GuestInfo.toDto(): GuestDto =
    GuestDto(
        id = profile.id,
        name = profile.name,
        canDownload = profile.canDownload,
        canUpload = profile.canUpload,
        createdAt = profile.createdAt,
        lastAccessAt = lastAccessAt,
        shelfIds = shelfIds,
        devices = devices.map { it.toDto() },
        highlights = impact.highlights,
        notes = impact.notes,
    )
