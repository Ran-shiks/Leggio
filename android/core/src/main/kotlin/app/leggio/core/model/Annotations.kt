package app.leggio.core.model

enum class AnnotationKind { HIGHLIGHT, BOOKMARK }

/**
 * Contract table `annotation`. `locatorJson` is stored as is (the web reader owns its format).
 * A note is the `note` field of a highlight. Deletion is logical: `deletedAt` is set.
 */
data class Annotation(
    val id: String,
    val bookId: String,
    val profileId: String,
    val kind: AnnotationKind,
    val color: Int?,
    val locatorJson: String,
    val quote: String?,
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val updatedByDeviceId: String,
)

/** What deleting a book would remove for one profile (US-2.10). */
data class ProfileImpact(
    val profileId: String,
    val highlights: Int,
    val notes: Int,
)

data class DeletionImpact(
    val perProfile: List<ProfileImpact>,
) {
    val highlights: Int get() = perProfile.sumOf { it.highlights }
    val notes: Int get() = perProfile.sumOf { it.notes }
}

/** A generated file: name for the share sheet and its UTF-8 text. */
data class ExportedFile(
    val fileName: String,
    val content: String,
)
