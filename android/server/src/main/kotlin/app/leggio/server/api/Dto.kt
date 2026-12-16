package app.leggio.server.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * JSON bodies of the HTTP API (DESIGN.md "API HTTP del server"). Field names here ARE the contract:
 * test agents and the web client use exactly these. Times are epoch milliseconds. Nullable fields are
 * always present in the output (explicitNulls = true in the server's Json).
 * `locator` fields are the web reader's locator JSON passed through untouched.
 */

@Serializable
data class ErrorBody(
    val error: ErrorDetail,
)

@Serializable
data class ErrorDetail(
    val code: String,
    val message: String,
)

/** 409 duplicate: the error plus the id of the book already in the library. */
@Serializable
data class DuplicateBody(
    val error: ErrorDetail,
    val existingBookId: String,
    val existingTitle: String,
)

// ---- auth ----

/** `POST /auth/join`. `name` for a new browser; `deviceId` + `deviceSecret` for a known one; `label` is the name shown on the phone. */
@Serializable
data class JoinRequestDto(
    val code: String,
    val label: String? = null,
    val name: String? = null,
    val deviceId: String? = null,
    val deviceSecret: String? = null,
)

/** 202 answer of `POST /auth/join`. The secret is returned only here. */
@Serializable
data class JoinPendingDto(
    val status: String = "waiting_for_approval",
    val requestId: String,
    val deviceId: String,
    val deviceSecret: String,
    val message: String,
)

/** 200 answer of `POST /auth/join` and of an approved `GET /auth/requests/{id}`. */
@Serializable
data class JoinOkDto(
    val status: String = "entered",
    val me: MeDto,
)

/** `GET /auth/requests/{id}`. `status` is pending, approved (then `me` is set and the cookie is sent), rejected or expired. */
@Serializable
data class RequestStatusDto(
    val status: String,
    val message: String? = null,
    val me: MeDto? = null,
)

@Serializable
data class PermissionsDto(
    val canDownload: Boolean,
    val canUpload: Boolean,
)

@Serializable
data class ProfileDto(
    val id: String,
    val name: String,
    val role: String,
)

/** `GET /me`. `role` is "owner" (admin) in T3. */
@Serializable
data class MeDto(
    val profile: ProfileDto,
    val role: String,
    val permissions: PermissionsDto,
    val device: DeviceDto,
)

// ---- books and shelves ----

/**
 * One book, for the list and the details. `progression`, `status` and `lastOpenedAt` are the profile's reading state
 * (null when never opened). `fileUrl` / `coverUrl` are paths on the same origin. `format` is "epub" or "pdf",
 * `source` is "import", "share" or "upload".
 */
@Serializable
data class BookDto(
    val id: String,
    val format: String,
    val title: String,
    val author: String,
    val fileUrl: String,
    val coverUrl: String?,
    val hasText: Boolean?,
    val sizeBytes: Long,
    val source: String,
    val addedAt: Long,
    val shelfIds: List<String>,
    val progression: Double?,
    val status: String?,
    val lastOpenedAt: Long?,
)

/** `PATCH /books/{id}`: only the fields present are changed. `shelfIds` replaces the shelves of the book. */
@Serializable
data class BookPatchDto(
    val title: String? = null,
    val author: String? = null,
    val shelfIds: List<String>? = null,
)

@Serializable
data class ShelfDto(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val bookCount: Int,
)

@Serializable
data class ShelfCreateDto(
    val name: String,
)

/** `PATCH /shelves/{id}`: rename and/or reorder. */
@Serializable
data class ShelfPatchDto(
    val name: String? = null,
    val sortOrder: Int? = null,
)

@Serializable
data class ProfileImpactDto(
    val profileId: String,
    val highlights: Int,
    val notes: Int,
)

/** `GET /books/{id}/deletion-impact`: totals and the split by profile. */
@Serializable
data class DeletionImpactDto(
    val highlights: Int,
    val notes: Int,
    val perProfile: List<ProfileImpactDto>,
)

// ---- state, annotations, reader settings, colours ----

/** `GET`/`PUT /books/{id}/state`. `status` is to_read, reading or finished. PUT body: `locator`, `progression`, `status` optional. */
@Serializable
data class StateDto(
    val bookId: String,
    val locator: JsonElement?,
    val progression: Double,
    val status: String,
)

@Serializable
data class StatePutDto(
    val locator: JsonElement,
    val progression: Double,
    val status: String? = null,
)

/** Same JSON as the web reader's `Annotation` (web/reader/src/host/Host.ts). `kind` is highlight or bookmark. */
@Serializable
data class AnnotationDto(
    val id: String,
    val bookId: String,
    val kind: String,
    val color: Int?,
    val locator: JsonElement,
    val quote: String?,
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val readOnly: Boolean? = null,
    /** T4: owner of the annotation; set (with [profileName]) only on overlay annotations of a guest shown to the admin. */
    val profileId: String? = null,
    val profileName: String? = null,
)

/** `PUT /settings/reader` and `GET`: `settings` is the reader's `ReaderSettings` JSON, null if never saved. */
@Serializable
data class ReaderSettingsDto(
    val settings: JsonElement?,
)

/** `GET`/`PUT /color-labels`: keys "1".."5". */
@Serializable
data class ColorLabelsDto(
    val colors: Map<String, String>,
)

// ---- devices and server ----

/** `GET /devices` items. `role` owner or guest; `status` pending, approved or revoked. */
@Serializable
data class DeviceDto(
    val id: String,
    val label: String,
    val profileId: String,
    val role: String,
    val status: String,
    val createdAt: Long,
    val lastSeenAt: Long?,
    val connected: Boolean,
)

@Serializable
data class DevicesDto(
    val devices: List<DeviceDto>,
)

/** `GET`/`PUT /settings/server`. A new port takes effect at the next start. */
@Serializable
data class ServerSettingsDto(
    val port: Int,
    val idleTimeoutMin: Int,
    val maxClients: Int,
    val maxUploadMb: Int,
    val backupReminderDays: Int,
)

/** `POST /server/stop` answer: 202 before the server goes down. */
@Serializable
data class StopAcceptedDto(
    val stopping: Boolean = true,
)

// ---- events (WebSocket) ----

/** Every frame server to browser: `{ "type": "event", "name": "...", "payload": {...} }` (same shape as the host's events). */
@Serializable
data class EventFrame(
    val type: String = "event",
    val name: String,
    val payload: JsonElement,
)

@Serializable
data class AnnotationDeletedPayload(
    val id: String,
    val bookId: String,
)

@Serializable
data class StateChangedPayload(
    val bookId: String,
    val locator: JsonElement?,
    val progression: Double,
    val deviceLabel: String,
)

@Serializable
data class ServerStoppingPayload(
    val inSeconds: Int,
    val reason: String,
)

/**
 * Browser to server: `{ "type": "heartbeat", "bookId": "...", "clientTime": 1797330000000 }` every 30 s.
 * T5: `clientTime` = the browser's `Date.now()`; the server derives the clock offset from it (absent in T3/T4 clients).
 */
@Serializable
data class HeartbeatFrame(
    val type: String = "heartbeat",
    val bookId: String? = null,
    val clientTime: Long? = null,
)

// ---- guests (T4) ----

/** One guest in `GET /profiles`. `shelfIds` are the shared shelves, `devices` the guest's devices (any status). */
@Serializable
data class GuestDto(
    val id: String,
    val name: String,
    val canDownload: Boolean,
    val canUpload: Boolean,
    val createdAt: Long,
    val lastAccessAt: Long?,
    val shelfIds: List<String>,
    val devices: List<DeviceDto>,
    /** What `DELETE /profiles/{id}` would remove, for the confirmation ("8 highlights and 2 notes"). */
    val highlights: Int,
    val notes: Int,
)

/** `GET /profiles` (guests only, owner excluded). */
@Serializable
data class GuestsDto(
    val profiles: List<GuestDto>,
)

/** `PATCH /profiles/{id}`: any field may be missing. */
@Serializable
data class ProfilePatchDto(
    val name: String? = null,
    val canDownload: Boolean? = null,
    val canUpload: Boolean? = null,
)

/** `PUT /profiles/{id}/shelves` body and answer. */
@Serializable
data class ProfileShelvesDto(
    val shelfIds: List<String>,
)

/** `POST /devices/{id}/demote` body: the name of the new guest profile. Answer: [GuestDto]. */
@Serializable
data class DemoteRequestDto(
    val name: String,
)

/** One guest on `GET /books/{id}/overlays`: `shown` is the switch "Show notes of <name>". */
@Serializable
data class OverlayGuestDto(
    val profileId: String,
    val name: String,
    val shown: Boolean,
)

@Serializable
data class OverlaysDto(
    val guests: List<OverlayGuestDto>,
)

/** `PUT /books/{id}/overlays` body: the guests whose notes are shown on this book (replaces the set). Answer: [OverlaysDto]. */
@Serializable
data class OverlaysPutDto(
    val profileIds: List<String>,
)

// ---- offline queue, backup (T5) ----

/**
 * One queued change. `type` is `annotation.upsert` (payload = [AnnotationDto], `id` generated by the browser),
 * `annotation.delete` (payload = [SyncDeletePayload]) or `state.put` (payload = [SyncStatePayload]).
 * `clientUpdatedAt` is the browser's `Date.now()` when the user made the change.
 */
@Serializable
data class SyncOpDto(
    val opId: String,
    val type: String,
    val payload: JsonElement,
    val clientUpdatedAt: Long,
)

/** `POST /sync` body. An empty `ops` list is valid. At most 500 ops per request, else 400 `bad_request`. */
@Serializable
data class SyncRequestDto(
    val ops: List<SyncOpDto>,
    /** Browser clock (epoch ms) when the request was built; the server measures the device's clock offset from it. Additive, optional. */
    val clientTime: Long? = null,
)

@Serializable
data class SyncDeletePayload(
    val id: String,
    val bookId: String,
)

@Serializable
data class SyncStatePayload(
    val bookId: String,
    val locator: JsonElement,
    val progression: Double,
    val status: String? = null,
)

/** `status` is applied, duplicate, superseded or rejected; `error` is `not_found` / `bad_request` for rejected, else null. */
@Serializable
data class SyncResultDto(
    val opId: String,
    val status: String,
    val effectiveAt: Long,
    val error: String? = null,
)

/** `POST /sync` answer (200), one result per op in the same order. `clockOffsetMs` = the offset used for the session's device. */
@Serializable
data class SyncResponseDto(
    val results: List<SyncResultDto>,
    val serverTime: Long,
    val clockOffsetMs: Long,
)

/** `POST /backup/restore` answer (200): the data was replaced; the server restarts and every session ends. */
@Serializable
data class RestoreResultDto(
    val restored: Boolean = true,
    val restarting: Boolean = true,
    val bookCount: Int,
)
