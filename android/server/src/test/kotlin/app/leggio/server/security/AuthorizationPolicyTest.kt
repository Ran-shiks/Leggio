package app.leggio.server.security

import app.leggio.core.model.Role
import app.leggio.server.testing.TestClient
import app.leggio.server.testing.TestServer
import app.leggio.server.testing.TestServerFactory
import app.leggio.server.testing.clientFor
import app.leggio.server.testing.seedAdminDevice
import app.leggio.server.testing.seedGuest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** T4 "Verify first" 1: one place for authorisation, and no route without a rule. */
class AuthorizationPolicyTest {
    private lateinit var t: TestServer

    @BeforeEach
    fun start() {
        t = TestServerFactory.create().start()
    }

    @AfterEach
    fun stop() {
        t.close()
    }

    private val owner = Principal(Role.OWNER, canDownload = true, canUpload = true)
    private val guest = Principal(Role.GUEST, canDownload = false, canUpload = false)
    private val guestDownload = Principal(Role.GUEST, canDownload = true, canUpload = false)
    private val guestUpload = Principal(Role.GUEST, canDownload = false, canUpload = true)

    // ---- every route has a rule ----

    @Test
    fun everyRegisteredRouteHasARule() {
        val routes = t.server.registeredRoutes()
        assertTrue(routes.size >= 40, "suspiciously few routes: ${routes.size}")
        assertTrue(routes.all { it.path.startsWith("/api/v1") }, "only /api/v1 routes are listed: $routes")
        val missing = routes.filter { AuthorizationPolicy.ruleFor(it.method, it.path) == null }
        assertTrue(missing.isEmpty(), "routes without an authorisation rule: $missing")
    }

    @Test
    fun theEnumerationKnowsTheRoutesOfDesign() {
        val listed =
            t.server
                .registeredRoutes()
                .map { it.method to it.path }
                .toSet()
        for (expected in DESIGN_ROUTES) {
            assertTrue(expected in listed, "route $expected is not registered; got ${listed.toList().sortedBy { it.second + it.first }}")
        }
    }

    @Test
    fun aRouteWithoutARuleIsDenied() {
        assertNull(AuthorizationPolicy.ruleFor("GET", "/api/v1/no-such-route"))
        assertEquals(Decision.Forbidden, AuthorizationPolicy.decide("GET", "/api/v1/no-such-route", owner))
        assertEquals(Decision.Forbidden, AuthorizationPolicy.decide("DELETE", "/api/v1/no-such-route", guest))
    }

    // ---- the table of DESIGN.md ----

    @Test
    fun rulesFollowTheDesignTable() {
        fun rule(
            method: String,
            path: String,
            download: Boolean = false,
        ) = AuthorizationPolicy.ruleFor(method, path, download)
        assertEquals(AccessRule.Public, rule("POST", "/api/v1/auth/join"))
        assertEquals(AccessRule.Public, rule("GET", "/api/v1/auth/requests/{id}"))
        assertEquals(AccessRule.AnySession, rule("POST", "/api/v1/auth/logout"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/me"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/books"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/books/{id}"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/books/{id}/cover"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/books/{id}/file"))
        assertEquals(AccessRule.OwnerOrPermission(Permission.DOWNLOAD), rule("GET", "/api/v1/books/{id}/file", download = true))
        assertEquals(AccessRule.OwnerOrPermission(Permission.UPLOAD), rule("POST", "/api/v1/books"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/shelves"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/books/{id}/state"))
        assertEquals(AccessRule.AnySession, rule("PUT", "/api/v1/books/{id}/state"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/books/{id}/annotations"))
        assertEquals(AccessRule.AnySession, rule("POST", "/api/v1/annotations"))
        assertEquals(AccessRule.AnySession, rule("PATCH", "/api/v1/annotations/{id}"))
        assertEquals(AccessRule.AnySession, rule("DELETE", "/api/v1/annotations/{id}"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/books/{id}/annotations/export.md"))
        assertEquals(AccessRule.AnySession, rule("PUT", "/api/v1/settings/reader"))
        assertEquals(AccessRule.AnySession, rule("PUT", "/api/v1/color-labels"))
        assertEquals(AccessRule.AnySession, rule("GET", "/api/v1/events"))
        for ((method, path) in OWNER_ONLY) {
            assertEquals(AccessRule.OwnerOnly, rule(method, path), "$method $path")
        }
    }

    @Test
    fun decisionsFollowTheRoleAndThePermissions() {
        fun decide(
            rule: AccessRule,
            principal: Principal?,
        ) = AuthorizationPolicy.decide(rule, principal)
        assertEquals(Decision.Allow, decide(AccessRule.Public, null))
        for (rule in listOf(AccessRule.AnySession, AccessRule.OwnerOnly, AccessRule.OwnerOrPermission(Permission.UPLOAD))) {
            assertEquals(Decision.Unauthorized, decide(rule, null), "no session: $rule")
        }
        assertEquals(Decision.Allow, decide(AccessRule.AnySession, owner))
        assertEquals(Decision.Allow, decide(AccessRule.AnySession, guest))
        assertEquals(Decision.Allow, decide(AccessRule.OwnerOnly, owner))
        assertEquals(Decision.Forbidden, decide(AccessRule.OwnerOnly, guest))
        assertEquals(Decision.Forbidden, decide(AccessRule.OwnerOnly, guestDownload))
        assertEquals(Decision.Forbidden, decide(AccessRule.OwnerOnly, guestUpload))
        val download = AccessRule.OwnerOrPermission(Permission.DOWNLOAD)
        val upload = AccessRule.OwnerOrPermission(Permission.UPLOAD)
        assertEquals(Decision.Allow, decide(download, owner))
        assertEquals(Decision.Forbidden, decide(download, guest))
        assertEquals(Decision.Allow, decide(download, guestDownload))
        assertEquals(Decision.Forbidden, decide(download, guestUpload))
        assertEquals(Decision.Allow, decide(upload, owner))
        assertEquals(Decision.Forbidden, decide(upload, guest))
        assertEquals(Decision.Allow, decide(upload, guestUpload))
        assertEquals(Decision.Forbidden, decide(upload, guestDownload))
    }

    // ---- over the wire ----

    @Test
    fun everyOwnerOnlyRouteAnswers403ToAGuestAnd401WithoutSession() {
        val shelf = t.phone.createShelf("Novels")
        val book = t.phone.importFixture("emma.epub")
        t.deps.shelves.setBookShelves(book.id, listOf(shelf.id))
        val marco = t.seedGuest("Marco", shelfIds = listOf(shelf.id))
        val office = t.seedAdminDevice("Office PC")
        val browser = t.clientFor(marco, "192.168.1.61")
        val anonymous = t.client("192.168.1.62")

        val ownerOnly =
            t.server.registeredRoutes().filter { AuthorizationPolicy.ruleFor(it.method, it.path) == AccessRule.OwnerOnly }
        val found = ownerOnly.map { it.method to it.path }.toSet()
        for (expected in OWNER_ONLY) {
            assertTrue(
                expected in found,
                "$expected must be an owner-only route; found ${found.toList().sortedBy { it.second + it.first }}",
            )
        }

        fun concrete(path: String): String =
            path
                .replace("/books/{id}", "/books/${book.id}")
                .replace("/shelves/{id}", "/shelves/${shelf.id}")
                .replace("/profiles/{id}", "/profiles/${marco.profile.id}")
                .replace("/devices/{id}", "/devices/${office.deviceId}")
                .replace("{id}", "x")

        val notForbidden = mutableListOf<String>()
        val notUnauthorized = mutableListOf<String>()
        for (route in ownerOnly) {
            val path = concrete(route.path)
            val asGuest = send(browser, route.method, path)
            if (asGuest.status != 403 || asGuest.errorCode() != "forbidden") {
                notForbidden += "${route.method} $path -> ${asGuest.status} ${asGuest.text.take(80)}"
            }
            val asAnonymous = send(anonymous, route.method, path)
            if (asAnonymous.status != 401 || asAnonymous.errorCode() != "unauthorized") {
                notUnauthorized += "${route.method} $path -> ${asAnonymous.status}"
            }
        }
        assertTrue(notForbidden.isEmpty(), "owner-only routes that did not answer 403 forbidden to a guest: $notForbidden")
        assertTrue(notUnauthorized.isEmpty(), "owner-only routes that did not answer 401 without a session: $notUnauthorized")
        // Nothing was changed by the refused requests.
        assertEquals(1, t.phone.library().size)
        assertEquals(listOf("Novels"), t.phone.shelfNames())
        assertNotNull(t.repos.profiles.get(marco.profile.id))
    }

    private fun send(
        client: TestClient,
        method: String,
        path: String,
    ) = when (method) {
        "GET" -> client.get(path)
        "DELETE" -> client.delete(path)
        "POST" -> client.postJson(path)
        "PUT" -> client.putJson(path, "{}")
        "PATCH" -> client.patchJson(path, "{}")
        else -> error("unknown method $method")
    }

    private companion object {
        /** Routes of the DESIGN.md API table that the server must register. */
        val OWNER_ONLY =
            listOf(
                "PATCH" to "/api/v1/books/{id}",
                "DELETE" to "/api/v1/books/{id}",
                "PUT" to "/api/v1/books/{id}/cover",
                "GET" to "/api/v1/books/{id}/deletion-impact",
                "POST" to "/api/v1/shelves",
                "PATCH" to "/api/v1/shelves/{id}",
                "DELETE" to "/api/v1/shelves/{id}",
                "GET" to "/api/v1/books/{id}/overlays",
                "PUT" to "/api/v1/books/{id}/overlays",
                "GET" to "/api/v1/profiles",
                "PATCH" to "/api/v1/profiles/{id}",
                "DELETE" to "/api/v1/profiles/{id}",
                "PUT" to "/api/v1/profiles/{id}/shelves",
                "GET" to "/api/v1/devices",
                "POST" to "/api/v1/devices/{id}/revoke",
                "POST" to "/api/v1/devices/{id}/demote",
                "GET" to "/api/v1/settings/server",
                "PUT" to "/api/v1/settings/server",
                "POST" to "/api/v1/server/stop",
                "GET" to "/api/v1/backup",
                "POST" to "/api/v1/backup/restore",
            )

        val DESIGN_ROUTES =
            OWNER_ONLY +
                listOf(
                    "POST" to "/api/v1/auth/join",
                    "GET" to "/api/v1/auth/requests/{id}",
                    "POST" to "/api/v1/auth/logout",
                    "GET" to "/api/v1/me",
                    "GET" to "/api/v1/books",
                    "GET" to "/api/v1/books/{id}",
                    "GET" to "/api/v1/books/{id}/cover",
                    "GET" to "/api/v1/books/{id}/file",
                    "POST" to "/api/v1/books",
                    "GET" to "/api/v1/shelves",
                    "GET" to "/api/v1/books/{id}/state",
                    "PUT" to "/api/v1/books/{id}/state",
                    "GET" to "/api/v1/books/{id}/annotations",
                    "POST" to "/api/v1/annotations",
                    "PATCH" to "/api/v1/annotations/{id}",
                    "DELETE" to "/api/v1/annotations/{id}",
                    "GET" to "/api/v1/books/{id}/annotations/export.md",
                    "GET" to "/api/v1/settings/reader",
                    "PUT" to "/api/v1/settings/reader",
                    "GET" to "/api/v1/color-labels",
                    "PUT" to "/api/v1/color-labels",
                    "GET" to "/api/v1/events",
                )
    }
}
