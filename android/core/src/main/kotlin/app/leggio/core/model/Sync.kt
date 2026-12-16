package app.leggio.core.model

/** `type` of a queued operation (`POST /sync`, DESIGN.md). [wire] is the JSON value. */
enum class SyncOpType(
    val wire: String,
) {
    ANNOTATION_UPSERT("annotation.upsert"),
    ANNOTATION_DELETE("annotation.delete"),
    STATE_PUT("state.put"),
    ;

    companion object {
        fun fromWire(value: String): SyncOpType? = entries.firstOrNull { it.wire == value }
    }
}

/** What an operation changes, already parsed from the JSON payload by the server (core never sees JSON of the web reader). */
sealed interface SyncChange {
    /** Create or edit a highlight or bookmark. `annotation.profileId` is ignored: the session's profile owns it. */
    data class AnnotationUpsert(
        val annotation: Annotation,
    ) : SyncChange

    data class AnnotationDelete(
        val annotationId: String,
        val bookId: String,
    ) : SyncChange

    data class StatePut(
        val bookId: String,
        val locatorJson: String,
        val progression: Double,
        val status: ReadingStatus?,
    ) : SyncChange
}

/** One queued operation. [clientUpdatedAt] is the browser's own clock (epoch ms); the server corrects it. */
data class SyncOp(
    val opId: String,
    val change: SyncChange,
    val clientUpdatedAt: Long,
)

/** Outcome of one operation (`status` on the wire). */
enum class SyncStatus(
    val wire: String,
) {
    /** Applied now. */
    APPLIED("applied"),

    /** `opId` already applied earlier: nothing changed, answered as success so the browser drops it from the queue. */
    DUPLICATE("duplicate"),

    /** A newer change already exists (most recent wins): this one lost, nothing changed; also dropped from the queue. */
    SUPERSEDED("superseded"),

    /** Not allowed or invalid (book not visible, bad payload): nothing changed; dropped from the queue. */
    REJECTED("rejected"),
}

/**
 * @property effectiveAt the corrected time (epoch ms, server clock) the change was treated as made at; 0 for REJECTED.
 * @property errorCode `not_found` or `bad_request` for REJECTED, else null.
 */
data class SyncOpResult(
    val opId: String,
    val status: SyncStatus,
    val effectiveAt: Long,
    val errorCode: String? = null,
)

/** Answer of `SyncService.apply`; `clockOffsetMs` is the offset used for this device. */
data class SyncReport(
    val results: List<SyncOpResult>,
    val serverTime: Long,
    val clockOffsetMs: Long,
)
