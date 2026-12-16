package app.leggio.server.steps

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.server.support.GuestWorld
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

/** US-4.03: separate position, annotations, colour names and events for each profile. */
class GuestReadingSteps {
    private var marcoSocketBefore: app.leggio.server.testing.TestEventSocket? = null
    private var adminSocket: app.leggio.server.testing.TestEventSocket? = null

    private fun shareNovels(vararg guests: String) {
        GuestWorld.putOnShelf("Emma", "Novels")
        guests.forEach { GuestWorld.share(it, "Novels") }
    }

    @Given("the shelf {string} with {string} is shared with the guests {string} and {string}")
    fun sharedWithTwo(
        shelf: String,
        book: String,
        a: String,
        b: String,
    ) {
        assertEquals("Novels", shelf)
        assertEquals("Emma", book)
        shareNovels(a, b)
        GuestWorld.client(a)
        GuestWorld.client(b)
    }

    @Given("the shelf {string} with {string} is shared with the guest {string}")
    fun sharedWithOne(
        shelf: String,
        book: String,
        guest: String,
    ) {
        assertEquals("Novels", shelf)
        assertEquals("Emma", book)
        shareNovels(guest)
        GuestWorld.client(guest)
    }

    @Given("the shelf {string} with {string} is shared with him")
    fun sharedWithHim(
        shelf: String,
        book: String,
    ) {
        assertEquals("Novels", shelf)
        assertEquals("Emma", book)
        shareNovels(GuestWorld.lastGuest)
    }

    @Given("{string} is also shared with the guest {string}")
    fun alsoShared(
        shelf: String,
        guest: String,
    ) {
        GuestWorld.share(guest, shelf)
        GuestWorld.client(guest)
    }

    @Given("the admin is reading {string} at {int}% with a highlight on {string}")
    fun adminReading(
        title: String,
        percent: Int,
        quote: String,
    ) {
        val book = GuestWorld.bookId(title)
        t.phone.readUpTo(book, GuestWorld.locator(percent / 100.0).toString(), percent / 100.0)
        val now = t.clock.now()
        val saved =
            t.phone.saveAnnotation(
                Annotation(
                    id = "ann-admin-1",
                    bookId = book,
                    profileId = OWNER_PROFILE_ID,
                    kind = AnnotationKind.HIGHLIGHT,
                    color = 3,
                    locatorJson = GuestWorld.locator(0.6).toString(),
                    quote = quote,
                    note = null,
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                    updatedByDeviceId = "local",
                ),
            )
        GuestWorld.adminAnnotationId = saved.id
    }

    // ---- positions ----

    @Given("{string} read {string} up to {int}%")
    fun guestRead(
        guest: String,
        title: String,
        percent: Int,
    ) {
        val r =
            GuestWorld.client(guest).putJson(
                "/api/v1/books/${GuestWorld.bookId(title)}/state",
                """{"locator":${GuestWorld.locator(percent / 100.0)},"progression":${percent / 100.0}}""",
            )
        assertEquals(200, r.status, r.text)
    }

    @Then("the admin's position in {string} is still {int}%")
    fun adminPositionStill(
        title: String,
        percent: Int,
    ) {
        val book = GuestWorld.bookId(title)
        assertEquals(percent / 100.0, checkNotNull(t.repos.states.get(OWNER_PROFILE_ID, book)).progression, 0.0001)
        val r = GuestWorld.admin().get("/api/v1/books/$book/state")
        assertEquals(200, r.status, r.text)
        assertEquals(
            percent / 100.0,
            r
                .json()
                .jsonObject["progression"]!!
                .jsonPrimitive.content
                .toDouble(),
            0.0001,
        )
    }

    @Then("{string} has no position in {string}")
    fun hasNoPosition(
        guest: String,
        title: String,
    ) {
        val book = GuestWorld.bookId(title)
        assertNull(t.repos.states.get(GuestWorld.profileId(guest), book), "$guest must not inherit anyone's position")
        val r = GuestWorld.client(guest).get("/api/v1/books/$book/state")
        assertEquals(200, r.status, r.text)
        assertEquals(
            0.0,
            r
                .json()
                .jsonObject["progression"]!!
                .jsonPrimitive.content
                .toDouble(),
            0.0001,
        )
        assertTrue(r.json().jsonObject["locator"] is JsonNull || r.json().jsonObject["locator"] == null, r.text)
    }

    // ---- annotations ----

    @Given("{string} highlighted {string} with colour {int}")
    fun guestHighlighted(
        guest: String,
        quote: String,
        color: Int,
    ) {
        val r = GuestWorld.highlight(guest, GuestWorld.client(guest), "Emma", quote, color)
        assertEquals(201, r.status, r.text)
    }

    @When("{string} asks for her annotations in {string}")
    fun asksForAnnotations(
        guest: String,
        title: String,
    ) {
        ServerWorld.last = GuestWorld.client(guest).get("/api/v1/books/${GuestWorld.bookId(title)}/annotations")
        // The author still sees the highlight, so an empty list is a matter of ownership and not of a broken route.
        val author = GuestWorld.annotationIds.keys.firstOrNull { it != guest }
        if (author != null) {
            val own = GuestWorld.client(author).get("/api/v1/books/${GuestWorld.bookId(title)}/annotations")
            assertEquals(1, GuestWorld.array(own).size, own.text)
        }
    }

    @Then("the list is empty")
    fun listIsEmpty() {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(200, r.status, r.text)
        assertEquals(0, GuestWorld.array(r).size, r.text)
    }

    @When("{string} deletes that highlight")
    fun deletesHighlight(guest: String) {
        val id = GuestWorld.annotationIds.getValue(guest).last()
        val r = GuestWorld.client(guest).delete("/api/v1/annotations/$id")
        assertEquals(204, r.status, r.text)
    }

    @Then("it is deleted")
    fun itIsDeleted() {
        val guest = GuestWorld.annotationIds.keys.last()
        val id = GuestWorld.annotationIds.getValue(guest).last()
        val stored = checkNotNull(t.repos.annotations.get(id))
        assertNotNull(stored.deletedAt, "the highlight must be marked deleted")
        val list = GuestWorld.client(guest).get("/api/v1/books/${GuestWorld.bookId("Emma")}/annotations")
        assertFalse(list.text.contains(id), list.text)
    }

    @When("{string} tries to change an annotation of the admin through the API")
    fun triesToChangeAdminAnnotation(guest: String) {
        val id = checkNotNull(GuestWorld.adminAnnotationId)
        val client = GuestWorld.client(guest)
        ServerWorld.responses =
            listOf(
                client.patchJson("/api/v1/annotations/$id", """{"note":"changed by a guest","color":1}"""),
                client.delete("/api/v1/annotations/$id"),
            )
        val stored = checkNotNull(t.repos.annotations.get(id))
        assertNull(stored.deletedAt, "the admin's annotation must not be deleted")
        assertNull(stored.note, "the admin's annotation must not be changed")
        assertEquals(3, stored.color)
    }

    // ---- colour names ----

    @When("{string} renames colour {int} to {string}")
    fun renamesColour(
        guest: String,
        colour: Int,
        name: String,
    ) {
        val before = GuestWorld.admin().get("/api/v1/color-labels")
        assertEquals(200, before.status, before.text)
        GuestWorld.adminColorBefore =
            before
                .json()
                .jsonObject["colors"]!!
                .jsonObject["$colour"]
                ?.jsonPrimitive
                ?.content
        val r = GuestWorld.client(guest).putJson("/api/v1/color-labels", """{"colors":{"$colour":"$name"}}""")
        assertEquals(200, r.status, r.text)
        val back = GuestWorld.client(guest).get("/api/v1/color-labels")
        assertEquals(
            name,
            back
                .json()
                .jsonObject["colors"]!!
                .jsonObject["$colour"]!!
                .jsonPrimitive.content,
        )
    }

    @Then("the admin's colour {int} keeps its name")
    fun adminColourKeeps(colour: Int) {
        val now = GuestWorld.admin().get("/api/v1/color-labels")
        assertEquals(200, now.status, now.text)
        val name =
            now
                .json()
                .jsonObject["colors"]!!
                .jsonObject["$colour"]
                ?.jsonPrimitive
                ?.content
        assertEquals(GuestWorld.adminColorBefore, name)
        assertFalse(name == "Funny", "the guest's name leaked to the admin")
        assertTrue(t.repos.colorLabels.get(OWNER_PROFILE_ID, colour) != "Funny")
    }

    // ---- events ----

    @Given("the admin has {string} open in a browser")
    fun adminHasOpen(title: String) {
        val socket = GuestWorld.admin().events()
        GuestWorld.sockets += socket
        socket.heartbeat(GuestWorld.bookId(title))
        adminSocket = socket
    }

    @When("{string} highlights text in {string}")
    fun guestHighlightsText(
        guest: String,
        title: String,
    ) {
        val socket = GuestWorld.client(guest).events()
        GuestWorld.sockets += socket
        marcoSocketBefore = socket
        val r = GuestWorld.highlight(guest, GuestWorld.client(guest), title, "Emma Woodhouse, handsome", 2)
        assertEquals(201, r.status, r.text)
    }

    @Then("the admin's browser receives no {string} event")
    fun adminReceivesNo(name: String) {
        val guestAnnotation =
            GuestWorld.annotationIds.values
                .flatten()
                .last()
        // The guest's own browser does get the event, so the event machinery works.
        val own = checkNotNull(marcoSocketBefore).awaitEvent(name, 3_000)
        assertTrue(own.payload.toString().contains(guestAnnotation), own.payload.toString())
        // A later event of the admin arrives after the guest's one would have: nothing from the guest may be in between.
        val now = t.clock.now()
        val saved =
            t.phone.saveAnnotation(
                Annotation(
                    "ann-admin-ping",
                    GuestWorld.bookId("Emma"),
                    OWNER_PROFILE_ID,
                    AnnotationKind.HIGHLIGHT,
                    1,
                    GuestWorld.locator(0.1).toString(),
                    "ping",
                    null,
                    now,
                    now,
                    null,
                    "local",
                ),
            )
        val socket = checkNotNull(adminSocket)
        socket.awaitEvent(name, 3_000)
        Thread.sleep(300)
        val seen = socket.frames.filter { it.name == name }
        assertTrue(seen.any { it.payload.toString().contains(saved.id) }, "the admin must still get his own events: ${socket.frames}")
        assertFalse(seen.any { it.payload.toString().contains(guestAnnotation) }, "the guest's annotation reached the admin: $seen")
        assertEquals(1, seen.size, "only the admin's own event may arrive: $seen")
    }
}
