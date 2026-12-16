package app.leggio.core.model

enum class BookFormat { EPUB, PDF }

enum class BookSource { IMPORT, SHARE, UPLOAD }

enum class ReadingStatus { TO_READ, READING, FINISHED }

enum class Role { OWNER, GUEST }

enum class DeviceStatus { PENDING, APPROVED, REVOKED }

/** Contract table `book`. Times are epoch milliseconds (UTC). `hasText` is null for EPUB. */
data class Book(
    val id: String,
    val sha256: String,
    val format: BookFormat,
    val title: String,
    val author: String,
    val coverPath: String?,
    val filePath: String,
    val sizeBytes: Long,
    val hasText: Boolean?,
    val source: BookSource,
    val addedByProfileId: String,
    val addedAt: Long,
)

/** Contract table `shelf`. */
data class Shelf(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
)

/** Contract table `reading_state`. `locatorJson` is stored as is (the web reader owns its format). */
data class ReadingState(
    val profileId: String,
    val bookId: String,
    val locatorJson: String?,
    val progression: Double,
    val status: ReadingStatus,
    val lastOpenedAt: Long?,
    val updatedAt: Long,
    val updatedByDeviceId: String,
)

/** Contract table `profile`. */
data class Profile(
    val id: String,
    val name: String,
    val role: Role,
    val canDownload: Boolean,
    val canUpload: Boolean,
    val createdAt: Long,
)

/** Contract table `device`. */
data class Device(
    val id: String,
    val profileId: String,
    val label: String,
    val secretHash: String?,
    val status: DeviceStatus,
    val settingsJson: String?,
    val createdAt: Long,
    val approvedAt: Long?,
    val lastSeenAt: Long?,
)

/** A book with the reading state of the current profile, as the library shows it. */
data class LibraryEntry(
    val book: Book,
    val state: ReadingState?,
)

/** A user-facing message: a key into the message catalog plus named arguments. Never raw text. */
data class Message(
    val key: String,
    val args: Map<String, String> = emptyMap(),
)

/** Result of an operation that can be refused with a message. */
sealed interface Outcome<out T> {
    data class Ok<T>(
        val value: T,
    ) : Outcome<T>

    data class Failed(
        val message: Message,
    ) : Outcome<Nothing>
}
