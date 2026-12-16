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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

/** US-4.06: "Show notes of ..." for the admin, and guests never seeing the admin's notes. */
class GuestOverlaySteps {
    private val adminQuotes = listOf("Admin private passage one", "Admin private passage two")

    private fun guestNameOf(switch: String): String = switch.removePrefix("Show notes of ")

    @Given("{string} highlighted {string} with colour {int} and the note {string}")
    fun highlightedWithNote(
        guest: String,
        quote: String,
        color: Int,
        note: String,
    ) {
        val r = GuestWorld.highlight(guest, GuestWorld.client(guest), "Emma", quote, color, note)
        assertEquals(201, r.status, r.text)
    }

    @Given("{string} is on for {string}")
    fun switchIsOn(
        switch: String,
        title: String,
    ) {
        val guest = guestNameOf(switch)
        val r =
            GuestWorld.admin().putJson(
                "/api/v1/books/${GuestWorld.bookId(title)}/overlays",
                """{"profileIds":["${GuestWorld.profileId(guest)}"]}""",
            )
        assertEquals(200, r.status, r.text)
        val shown = GuestWorld.array(r).firstOrNull { it.jsonObject["profileId"]!!.jsonPrimitive.content == GuestWorld.profileId(guest) }
        assertEquals("true", shown!!.jsonObject["shown"]!!.jsonPrimitive.content, r.text)
    }

    @When("I open {string} which Marco has also annotated")
    fun openPersuasion(title: String) {
        // Marco can annotate Persuasion because it is on his shared shelf; the switch is on for Emma only.
        GuestWorld.putOnShelf(title, "Novels")
        val r = GuestWorld.highlight("Marco", GuestWorld.client("Marco"), title, "Persuasion is a quieter book", 4, "Anne")
        assertEquals(201, r.status, r.text)
        ServerWorld.last = GuestWorld.admin().get("/api/v1/books/${GuestWorld.bookId(title)}/annotations")
    }

    @Then("Marco's annotations are not shown")
    fun marcosNotShown() {
        val persuasion = checkNotNull(ServerWorld.last)
        assertEquals(200, persuasion.status, persuasion.text)
        assertEquals(0, GuestWorld.array(persuasion).size, "Marco's notes must not appear on Persuasion: ${persuasion.text}")
        // On Emma the switch is on, so the same request does show them: the answer above is about the book, not a broken route.
        val emma = GuestWorld.admin().get("/api/v1/books/${GuestWorld.bookId("Emma")}/annotations")
        assertEquals(200, emma.status, emma.text)
        val marco = GuestWorld.array(emma).single().jsonObject
        assertEquals("Marco", marco["profileName"]!!.jsonPrimitive.content)
        assertEquals("true", marco["readOnly"]!!.jsonPrimitive.content)
        assertEquals("Irony", marco["note"]!!.jsonPrimitive.content)
        assertFalse(
            t.deps.overlays
                .shownGuestIds(GuestWorld.bookId("Persuasion"))
                .contains(GuestWorld.profileId("Marco")),
        )
    }

    @Given("the admin has highlights in {string}")
    fun adminHasHighlights(title: String) {
        val book = GuestWorld.bookId(title)
        val now = t.clock.now()
        adminQuotes.forEachIndexed { i, quote ->
            t.phone.saveAnnotation(
                Annotation(
                    id = "ann-admin-$i",
                    bookId = book,
                    profileId = OWNER_PROFILE_ID,
                    kind = AnnotationKind.HIGHLIGHT,
                    color = 1,
                    locatorJson = GuestWorld.locator(0.1 * (i + 1)).toString(),
                    quote = quote,
                    note = "Admin note $i",
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                    updatedByDeviceId = "local",
                ),
            )
        }
    }

    @Then("no request of {string} returns them")
    fun noRequestReturnsThem(guest: String) {
        val client = GuestWorld.client(guest)
        val book = GuestWorld.bookId("Emma")
        val answers =
            listOf(
                client.get("/api/v1/books/$book/annotations"),
                client.get("/api/v1/books/$book/annotations/export.md"),
                client.get("/api/v1/books/$book"),
                client.get("/api/v1/books/$book/state"),
            )
        answers.forEach { r ->
            assertEquals(200, r.status, r.text)
            adminQuotes.forEach { assertFalse(r.text.contains(it), "the admin's passage leaked into ${r.text}") }
            assertFalse(r.text.contains("Admin note"), r.text)
            assertFalse(r.text.contains("ann-admin-"), r.text)
        }
        // His own highlight is still there.
        assertTrue(answers[0].text.contains("Emma Woodhouse, handsome"), answers[0].text)
        assertEquals(1, GuestWorld.array(answers[0]).size)
    }
}
