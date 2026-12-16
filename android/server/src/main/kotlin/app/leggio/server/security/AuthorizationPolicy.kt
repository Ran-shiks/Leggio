package app.leggio.server.security

import app.leggio.core.model.Role

/** What a rule asks of the caller. */
enum class Permission { DOWNLOAD, UPLOAD }

/**
 * One rule per endpoint: who may call it. The ONLY place where "who may do what" is written (T4 "Verify first" 1).
 * Visibility of a particular book or shelf ("not found") is a separate, data-dependent check done through
 * `BookVisibility`; this policy decides on role and permissions only.
 */
sealed interface AccessRule {
    /** No session needed (`/auth/join`, `/auth/requests/{id}`, the JSON 404 catch-all). */
    data object Public : AccessRule

    /** Any logged-in profile, owner or guest (reading features). */
    data object AnySession : AccessRule

    /** Owner only; a guest gets 403 `forbidden`. */
    data object OwnerOnly : AccessRule

    /** Owner, or a guest whose profile has [permission] (`POST /books`, `GET /books/{id}/file?download=1`). */
    data class OwnerOrPermission(
        val permission: Permission,
    ) : AccessRule
}

/** The caller as the policy sees it: from the session and the profile row. Null = no valid session. */
data class Principal(
    val role: Role,
    val canDownload: Boolean,
    val canUpload: Boolean,
)

sealed interface Decision {
    data object Allow : Decision

    /** 401 `unauthorized`. */
    data object Unauthorized : Decision

    /** 403 `forbidden`. */
    data object Forbidden : Decision
}

/** A route as registered on the server: HTTP method and the path template, e.g. `GET`, `/api/v1/books/{id}`. */
data class RegisteredRoute(
    val method: String,
    val path: String,
)

/**
 * The central authorisation table. Every route under `/api/v1` (and the WebSocket `/api/v1/events`) must have a
 * rule; a test enumerates `LeggioServer.registeredRoutes()` and fails when [ruleFor] returns null. Deny by default:
 * [decide] answers [Decision.Forbidden] for a route without a rule.
 *
 * The server calls [decide] once per request from a single interceptor (installed in `leggioModule`), never from
 * individual handlers. The table is one line per route.
 */
object AuthorizationPolicy {
    private const val B = "/api/v1"
    private val METHODS = listOf("GET", "POST", "PUT", "PATCH", "DELETE")

    private fun rules(
        rule: AccessRule,
        vararg routes: String,
    ): List<Pair<Pair<String, String>, AccessRule>> =
        routes.map {
            val (method, path) = it.split(" ", limit = 2)
            (method to "$B$path") to rule
        }

    /** The table: one line per route. */
    private val table: Map<Pair<String, String>, AccessRule> =
        (
            rules(AccessRule.Public, "POST /auth/join", "GET /auth/requests/{id}") +
                METHODS.map { (it to "$B/{path...}") to AccessRule.Public } +
                rules(
                    AccessRule.AnySession,
                    "POST /auth/logout",
                    "GET /me",
                    "GET /books",
                    "GET /books/{id}",
                    "GET /books/{id}/cover",
                    "GET /books/{id}/file",
                    "GET /books/{id}/state",
                    "PUT /books/{id}/state",
                    "GET /books/{id}/annotations",
                    "GET /books/{id}/annotations/export.md",
                    "POST /annotations",
                    "PATCH /annotations/{id}",
                    "DELETE /annotations/{id}",
                    "GET /shelves",
                    "GET /settings/reader",
                    "PUT /settings/reader",
                    "GET /color-labels",
                    "PUT /color-labels",
                    "GET /events",
                    // T5: every session syncs its own queue (a guest only touches his own profile).
                    "POST /sync",
                ) +
                rules(
                    AccessRule.OwnerOnly,
                    "PATCH /books/{id}",
                    "DELETE /books/{id}",
                    "PUT /books/{id}/cover",
                    "GET /books/{id}/deletion-impact",
                    "GET /books/{id}/overlays",
                    "PUT /books/{id}/overlays",
                    "POST /shelves",
                    "PATCH /shelves/{id}",
                    "DELETE /shelves/{id}",
                    "GET /profiles",
                    "PATCH /profiles/{id}",
                    "DELETE /profiles/{id}",
                    "PUT /profiles/{id}/shelves",
                    "GET /devices",
                    "POST /devices/{id}/revoke",
                    "POST /devices/{id}/demote",
                    "GET /settings/server",
                    "PUT /settings/server",
                    "POST /server/stop",
                    "GET /backup",
                    "POST /backup/restore",
                ) +
                rules(AccessRule.OwnerOrPermission(Permission.UPLOAD), "POST /books")
        ).toMap()

    private val downloadRule = AccessRule.OwnerOrPermission(Permission.DOWNLOAD)

    /**
     * The rule of a route. [path] is the registered template (`/api/v1/books/{id}/file`), [method] upper-case.
     * [download] is true for `GET /books/{id}/file?download=1` (rule [AccessRule.OwnerOrPermission] with DOWNLOAD).
     * Null when nothing is defined for the route.
     */
    fun ruleFor(
        method: String,
        path: String,
        download: Boolean = false,
    ): AccessRule? {
        if (download && method == "GET" && path == "$B/books/{id}/file") return downloadRule
        return table[method to path]
    }

    /** Applies a rule to a caller. [principal] is null without a valid session. */
    fun decide(
        rule: AccessRule,
        principal: Principal?,
    ): Decision {
        if (rule == AccessRule.Public) return Decision.Allow
        if (principal == null) return Decision.Unauthorized
        val owner = principal.role == Role.OWNER
        val allowed =
            when (rule) {
                AccessRule.Public, AccessRule.AnySession -> true
                AccessRule.OwnerOnly -> owner
                is AccessRule.OwnerOrPermission ->
                    owner ||
                        when (rule.permission) {
                            Permission.DOWNLOAD -> principal.canDownload
                            Permission.UPLOAD -> principal.canUpload
                        }
            }
        return if (allowed) Decision.Allow else Decision.Forbidden
    }

    /** [ruleFor] then [decide]; a missing rule is [Decision.Forbidden]. */
    fun decide(
        method: String,
        path: String,
        principal: Principal?,
        download: Boolean = false,
    ): Decision {
        val rule = ruleFor(method, path, download) ?: return Decision.Forbidden
        return decide(rule, principal)
    }
}
