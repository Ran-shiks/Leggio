package app.leggio.core.model

/** What the phone owner answers to an approval request (besides rejecting it). */
enum class ApprovalChoice { ADMIN, GUEST }

enum class ApprovalStatus { PENDING, APPROVED, REJECTED, EXPIRED }

/** A browser waiting for the admin's answer on the phone. Lives at most [ApprovalRequest.LIFETIME_MS]. */
data class ApprovalRequest(
    val id: String,
    val deviceId: String,
    /** What the browser sent as its name, e.g. "Laptop – Chrome on Windows". */
    val label: String,
    val remoteAddress: String,
    val createdAt: Long,
    val expiresAt: Long,
    val status: ApprovalStatus,
) {
    companion object {
        const val LIFETIME_MS = 2 * 60 * 1000L
    }
}

/** Body of `POST /auth/join`, already decoded. `name` is for a new device, `deviceId`/`deviceSecret` for a known one. */
data class JoinAttempt(
    val code: String,
    val label: String?,
    val name: String?,
    val deviceId: String?,
    val deviceSecret: String?,
)

/** Why the server refuses an entry. `httpCode` is the `error.code` of the API; `key` is the message key. */
enum class AccessError(
    val httpCode: String,
    val key: String,
) {
    WRONG_CODE("wrong_code", "access.wrong_code"),
    TOO_MANY_ATTEMPTS("too_many_attempts", "access.too_many_attempts"),
    REVOKED("revoked", "access.revoked"),
    TOO_MANY_DEVICES("too_many_devices", "access.too_many_devices"),
    REQUEST_REJECTED("rejected", "access.rejected"),
    REQUEST_EXPIRED("expired", "access.no_answer"),
    NOT_FOUND("not_found", "error.not_found"),
}

/** A logged-in browser. `token` is the value of the `leggio_session` cookie. */
data class Session(
    val token: String,
    val deviceId: String,
    val profileId: String,
    val role: Role,
    val createdAt: Long,
)

sealed interface JoinResult {
    /** 200: the browser is in. */
    data class Entered(
        val session: Session,
    ) : JoinResult

    /** 202: the phone must decide. The secret is shown here once, only its SHA-256 is stored. */
    data class Waiting(
        val requestId: String,
        val deviceId: String,
        val deviceSecret: String,
    ) : JoinResult

    data class Refused(
        val error: AccessError,
        val message: Message,
    ) : JoinResult
}

/** Answer to `GET /auth/requests/{id}`. */
sealed interface RequestPoll {
    data object Pending : RequestPoll

    data class Approved(
        val session: Session,
    ) : RequestPoll

    data class Rejected(
        val message: Message,
    ) : RequestPoll

    data class Expired(
        val message: Message,
    ) : RequestPoll

    data class Refused(
        val error: AccessError,
        val message: Message,
    ) : RequestPoll
}

/** A device as the devices list shows it (phone screen and browser page). */
data class DeviceInfo(
    val id: String,
    val label: String,
    val profileId: String,
    val role: Role,
    val status: DeviceStatus,
    val createdAt: Long,
    val lastSeenAt: Long?,
    /** True while the device holds an open session. */
    val connected: Boolean,
)

/** Keys `server.port`, `server.idle_timeout_min`, `server.max_clients`, `server.max_upload_mb`, `backup.reminder_days`. */
data class ServerSettings(
    val port: Int = 8080,
    val idleTimeoutMin: Int = 30,
    val maxClients: Int = 5,
    val maxUploadMb: Int = 300,
    val backupReminderDays: Int = 30,
)

/** Kind of network an address belongs to (US-3.02). */
enum class NetworkKind { WIFI, HOTSPOT }

/** One IPv4 address of the phone on one network interface. `interfaceName` is e.g. "wlan0". */
data class NetworkAddress(
    val host: String,
    val kind: NetworkKind,
    val interfaceName: String,
)

/** What the server screen shows for an address: "http://192.168.1.23:8080" labelled Wi-Fi or Hotspot. */
data class ServerAddress(
    val url: String,
    val kind: NetworkKind,
)

/** State of the server as the app shows it. */
data class ServerStatus(
    val running: Boolean,
    val port: Int,
    val addresses: List<ServerAddress>,
    /** 6 digits, null when not running. */
    val accessCode: String?,
    /** Epoch millis of the start; the notification shows "Running for N min" from it. */
    val startedAt: Long?,
) {
    companion object {
        val STOPPED = ServerStatus(running = false, port = 0, addresses = emptyList(), accessCode = null, startedAt = null)
    }
}

/** Why the server is going down (`server.stopping` event, `reason`). */
enum class StopReason(
    val wire: String,
) {
    STOP("stop"),
    IDLE("idle"),
}

/** Changes that the server forwards to the browsers (DESIGN.md, "Eventi in tempo reale"). */
sealed interface DomainEvent {
    data class AnnotationChanged(
        val annotation: Annotation,
    ) : DomainEvent

    data class AnnotationDeleted(
        val id: String,
        val bookId: String,
        val profileId: String,
    ) : DomainEvent

    data class StateChanged(
        val profileId: String,
        val bookId: String,
        val locatorJson: String?,
        val progression: Double,
        val deviceId: String,
        val deviceLabel: String,
    ) : DomainEvent

    data class LibraryChanged(
        val profileId: String?,
    ) : DomainEvent

    data class ServerStopping(
        val inSeconds: Int,
        val reason: StopReason,
    ) : DomainEvent

    data class SessionRevoked(
        val deviceId: String,
    ) : DomainEvent
}

/** Result of `POST /books` for the upload service. */
sealed interface UploadResult {
    data class Created(
        val book: Book,
    ) : UploadResult

    data class Duplicate(
        val existing: Book,
        val message: Message,
    ) : UploadResult

    data class TooLarge(
        val maxMb: Int,
        val message: Message,
    ) : UploadResult

    data class UnsupportedFormat(
        val message: Message,
    ) : UploadResult
}
