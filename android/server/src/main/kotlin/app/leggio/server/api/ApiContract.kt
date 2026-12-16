package app.leggio.server.api

/** Names fixed by DESIGN.md. Routes, DTOs and tests all refer to these constants. */
object ApiPaths {
    const val BASE = "/api/v1"
    const val AUTH_JOIN = "$BASE/auth/join"
    const val AUTH_REQUEST = "$BASE/auth/requests/{id}"
    const val AUTH_LOGOUT = "$BASE/auth/logout"
    const val ME = "$BASE/me"
    const val BOOKS = "$BASE/books"
    const val BOOK = "$BASE/books/{id}"
    const val BOOK_COVER = "$BASE/books/{id}/cover"
    const val BOOK_FILE = "$BASE/books/{id}/file"
    const val BOOK_DELETION_IMPACT = "$BASE/books/{id}/deletion-impact"
    const val BOOK_STATE = "$BASE/books/{id}/state"
    const val BOOK_ANNOTATIONS = "$BASE/books/{id}/annotations"
    const val BOOK_EXPORT = "$BASE/books/{id}/annotations/export.md"
    const val SHELVES = "$BASE/shelves"
    const val SHELF = "$BASE/shelves/{id}"
    const val ANNOTATIONS = "$BASE/annotations"
    const val ANNOTATION = "$BASE/annotations/{id}"
    const val SETTINGS_READER = "$BASE/settings/reader"
    const val SETTINGS_SERVER = "$BASE/settings/server"
    const val COLOR_LABELS = "$BASE/color-labels"
    const val DEVICES = "$BASE/devices"
    const val DEVICE_REVOKE = "$BASE/devices/{id}/revoke"
    const val BACKUP = "$BASE/backup"
    const val BACKUP_RESTORE = "$BASE/backup/restore"
    const val DEVICE_DEMOTE = "$BASE/devices/{id}/demote"
    const val PROFILES = "$BASE/profiles"
    const val PROFILE = "$BASE/profiles/{id}"
    const val PROFILE_SHELVES = "$BASE/profiles/{id}/shelves"
    const val BOOK_OVERLAYS = "$BASE/books/{id}/overlays"
    const val SERVER_STOP = "$BASE/server/stop"
    const val SYNC = "$BASE/sync"
    const val EVENTS = "$BASE/events"

    /** Mounted only when `ServerConfig.demo` is true (see the design notes). */
    const val DEMO = "/__demo"

    const val SESSION_COOKIE = "leggio_session"
}

/** `error.code` values. */
object ErrorCodes {
    const val WRONG_CODE = "wrong_code"
    const val TOO_MANY_ATTEMPTS = "too_many_attempts"
    const val REVOKED = "revoked"
    const val TOO_MANY_DEVICES = "too_many_devices"
    const val UNAUTHORIZED = "unauthorized"
    const val FORBIDDEN = "forbidden"
    const val NOT_FOUND = "not_found"
    const val BAD_REQUEST = "bad_request"
    const val DUPLICATE = "duplicate"
    const val TOO_LARGE = "too_large"

    /** A request body over the limit of its route (413). */
    const val PAYLOAD_TOO_LARGE = "payload_too_large"
    const val UNSUPPORTED_FORMAT = "unsupported_format"

    /** `POST /backup/restore` with a file that is not a Leggio backup (400, message `backup.not_leggio`). */
    const val NOT_A_BACKUP = "not_a_backup"

    /** Backup of a newer format (400, message `backup.newer_version`). */
    const val BACKUP_TOO_NEW = "backup_too_new"

    /** Demo server only: the simulated "phone not reachable" state (503). */
    const val UNAVAILABLE = "unavailable"
}

/** `name` of the WebSocket event frames. */
object EventNames {
    const val ANNOTATION_CHANGED = "annotation.changed"
    const val ANNOTATION_DELETED = "annotation.deleted"
    const val STATE_CHANGED = "state.changed"
    const val LIBRARY_CHANGED = "library.changed"
    const val SERVER_STOPPING = "server.stopping"
    const val SESSION_REVOKED = "session.revoked"
    const val HEARTBEAT = "heartbeat"
}
