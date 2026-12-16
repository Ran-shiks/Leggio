package app.leggio.server.steps

import app.leggio.server.support.GuestWorld
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

/** US-4.02: guests see only the shelves shared with them. */
class GuestVisibilitySteps {
    private fun libraryOf(name: String) = GuestWorld.client(name).get("/api/v1/books")

    private fun shelvesOf(name: String) = GuestWorld.client(name).get("/api/v1/shelves")

    @Given("the shelves {string} with {string} and {string} with {string} exist")
    fun shelvesExist(
        shelfA: String,
        bookA: String,
        shelfB: String,
        bookB: String,
    ) {
        GuestWorld.putOnShelf(bookA, shelfA)
        GuestWorld.putOnShelf(bookB, shelfB)
    }

    @Given("the book {string} is on no shelf")
    fun bookOnNoShelf(title: String) {
        val id = GuestWorld.bookId(title)
        assertTrue(
            t.repos.shelves
                .shelfIds(id)
                .isEmpty(),
        )
    }

    @Given("{string} is a guest connected from a browser")
    fun guestConnected(name: String) {
        GuestWorld.client(name)
        val me = GuestWorld.client(name).get("/api/v1/me")
        assertEquals(200, me.status, me.text)
        assertEquals("guest", GuestWorld.field(me, "role"), "the session must be a guest session: ${me.text}")
    }

    @Given("{string} is another guest")
    fun anotherGuest(name: String) {
        guestConnected(name)
    }

    @When("{string} opens the library")
    fun opensLibrary(name: String) {
        ServerWorld.last = libraryOf(name)
    }

    @Then("the library is empty")
    fun libraryIsEmpty() {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(200, r.status, r.text)
        assertEquals(emptyList<String>(), GuestWorld.titles(r), r.text)
        val shelves = shelvesOf(GuestWorld.lastGuest)
        assertEquals(200, shelves.status, shelves.text)
        assertEquals(emptyList<String>(), GuestWorld.names(shelves), "a new guest sees no shelf: ${shelves.text}")
    }

    @Then("he sees {string}")
    fun heSees(text: String) {
        // The server sends no text for an empty library: the web page shows the catalogue message (`library.empty_guest`).
        assertEquals(
            text,
            t.deps.messages.format(
                app.leggio.core.model
                    .Message("library.empty_guest"),
            ),
        )
        assertEquals(emptyList<String>(), GuestWorld.titles(checkNotNull(ServerWorld.last)))
    }

    @When("I share the shelf {string} with {string}")
    fun shareShelf(
        shelf: String,
        guest: String,
    ) {
        GuestWorld.share(guest, shelf)
    }

    @When("I share the shelf {string} with {string} only")
    fun shareShelfOnly(
        shelf: String,
        guest: String,
    ) {
        GuestWorld.share(guest, shelf)
    }

    @Given("I shared only the shelf {string} with {string}")
    fun sharedOnly(
        shelf: String,
        guest: String,
    ) {
        GuestWorld.share(guest, shelf)
    }

    @Then("{string} sees {string} in his library")
    fun seesInLibrary(
        guest: String,
        title: String,
    ) {
        val r = libraryOf(guest)
        assertEquals(200, r.status, r.text)
        assertEquals(listOf(title), GuestWorld.titles(r), r.text)
        val shelves = shelvesOf(guest)
        assertEquals(listOf("Novels"), GuestWorld.names(shelves), shelves.text)
    }

    @Then("{string} does not see {string} or {string}")
    fun doesNotSeeTwo(
        guest: String,
        a: String,
        b: String,
    ) {
        val titles = GuestWorld.titles(libraryOf(guest))
        assertFalse(a in titles || b in titles, "$guest sees $titles")
        val shelves = GuestWorld.names(shelvesOf(guest))
        assertFalse("Private" in shelves, "shelves: $shelves")
    }

    @Then("{string} does not see {string}")
    fun doesNotSee(
        guest: String,
        title: String,
    ) {
        val r = libraryOf(guest)
        assertEquals(200, r.status, r.text)
        assertFalse(title in GuestWorld.titles(r), "$guest sees ${GuestWorld.titles(r)}")
        assertEquals(emptyList<String>(), GuestWorld.names(shelvesOf(guest)))
    }

    @When("{string} asks the server for the book {string} or its file")
    fun asksForBookOrFile(
        guest: String,
        title: String,
    ) {
        val client = GuestWorld.client(guest)
        val id = GuestWorld.bookId(title)
        ServerWorld.responses =
            listOf(
                client.get("/api/v1/books/$id"),
                client.get("/api/v1/books/$id/file"),
                client.get("/api/v1/books/$id/cover"),
                client.get("/api/v1/books/$id/state"),
                client.get("/api/v1/books/$id/annotations"),
                client.get("/api/v1/books/$id/annotations/export.md"),
                client.getRange("/api/v1/books/$id/file", 0, 99),
            )
        // A book that is not shared and a book that does not exist look the same.
        val missing = client.get("/api/v1/books/no-such-book")
        assertEquals(404, missing.status)
        ServerWorld.responses.forEach { assertEquals(missing.text, it.text, "the answer must not reveal that the book exists") }
    }
}
