package app.leggio.server.steps

import app.leggio.core.model.Outcome
import app.leggio.server.support.GuestWorld
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/** US-4.04 download and upload permissions, US-4.05 management requests refused to guests. */
class GuestPermissionSteps {
    private fun fileUrl(title: String) = "/api/v1/books/${GuestWorld.bookId(title)}/file"

    private fun forbidden(r: app.leggio.server.testing.TestResponse) {
        assertEquals(403, r.status, r.text)
        assertEquals("forbidden", r.errorCode(), r.text)
    }

    // ---- US-4.04 ----

    @When("{string} asks for the file of {string} as a download")
    fun asksDownload(
        guest: String,
        title: String,
    ) {
        ServerWorld.last = GuestWorld.client(guest).get("${fileUrl(title)}?download=1")
    }

    @When("{string} uploads {string}")
    fun guestUploads(
        guest: String,
        file: String,
    ) {
        GuestWorld.admin()
        ServerWorld.last =
            GuestWorld.client(guest).upload(
                file,
                app.leggio.server.testing.Fixtures
                    .bytes(file),
            )
    }

    @When("{string} asks for the file of {string} to read it")
    fun asksToRead(
        guest: String,
        title: String,
    ) {
        ServerWorld.last = GuestWorld.client(guest).get(fileUrl(title))
    }

    @Then("he receives the file")
    fun receivesFile() {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(200, r.status, r.text)
        assertArrayEquals(GuestWorld.fixtureBytes("Emma"), r.body)
    }

    @When("I allow {string} to download")
    fun allowDownload(guest: String) {
        val outcome = t.phone.setGuestPermissions(GuestWorld.profileId(guest), canDownload = true)
        assertTrue(outcome is Outcome.Ok, "$outcome")
    }

    @Given("I allowed {string} to upload")
    fun allowedUpload(guest: String) {
        val outcome = t.phone.setGuestPermissions(GuestWorld.profileId(guest), canUpload = true)
        assertTrue(outcome is Outcome.Ok, "$outcome")
        GuestWorld.client(guest)
    }

    @Then("{string} can download {string}")
    fun canDownload(
        guest: String,
        title: String,
    ) {
        val r = GuestWorld.client(guest).get("${fileUrl(title)}?download=1")
        assertEquals(200, r.status, r.text)
        assertTrue(r.header("Content-Disposition")!!.startsWith("attachment"), r.header("Content-Disposition"))
        assertArrayEquals(GuestWorld.fixtureBytes(title), r.body)
        val me = GuestWorld.client(guest).get("/api/v1/me")
        assertEquals(
            "true",
            me
                .json()
                .jsonObject["permissions"]!!
                .jsonObject["canDownload"]!!
                .jsonPrimitive.content,
        )
    }

    @Then("the guest {string} still cannot download")
    fun stillCannotDownload(guest: String) {
        forbidden(GuestWorld.client(guest).get("${fileUrl("Emma")}?download=1"))
    }

    @Then("the book was added by {string}")
    fun addedBy(guest: String) {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(201, r.status, r.text)
        val book = checkNotNull(t.repos.books.get(ServerWorld.str(r, "id")!!))
        assertEquals(GuestWorld.profileId(guest), book.addedByProfileId)
    }

    // ---- US-4.05 ----

    private fun concrete(request: String): Pair<String, String> {
        val (method, template) = request.split(" ", limit = 2)
        val path =
            template
                .replace("{Emma}", GuestWorld.bookId("Emma"))
                .replace("{Novels}", GuestWorld.shelfId("Novels"))
                .replace("{Marco}", GuestWorld.profileId("Marco"))
        return method to "/api/v1$path"
    }

    private fun snapshot(): List<Any?> =
        listOf(
            t.repos.books
                .list()
                .map { it.id to it.title },
            t.repos.shelves
                .list()
                .map { it.id to it.name },
            t.repos.profiles.list(),
            t.repos.serverSettings.get(),
            t.repos.guestStore.guestIds(GuestWorld.bookId("Emma")),
        )

    @When("{string} sends the request {string}")
    fun sendsRequest(
        guest: String,
        request: String,
    ) {
        val client = GuestWorld.client(guest)
        val (method, path) = concrete(request)
        val before = snapshot()
        ServerWorld.last =
            when (method) {
                "GET" -> client.get(path)
                "DELETE" -> client.delete(path)
                "POST" -> client.postJson(path, if (path.endsWith("/shelves")) """{"name":"Mine"}""" else "{}")
                "PUT" -> client.putJson(path, if (path.endsWith("/overlays")) """{"profileIds":[]}""" else "{}")
                "PATCH" -> client.patchJson(path, """{"title":"Hacked","name":"Hacked","canDownload":true}""")
                else -> error("unknown method $method")
            }
        assertEquals(before, snapshot(), "a refused request must not change anything")
    }
}
