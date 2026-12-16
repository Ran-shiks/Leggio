package app.leggio.core.steps

import app.leggio.core.support.World
import io.cucumber.java.Before
import io.cucumber.java.en.Then
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

class CommonSteps {
    @Before
    fun freshWorld() {
        World.reset()
    }

    @Then("I see the message {string}")
    fun iSeeTheMessage(expected: String) {
        assertTrue(World.messages.isNotEmpty(), "no message was produced")
        val shown = World.messages.map { World.text(it) }
        assertTrue(expected in shown, "expected message \"$expected\" but got $shown")
    }

    @Then("the library is empty")
    fun theLibraryIsEmpty() {
        assertEquals(emptyList<String>(), World.books.list().map { it.title })
    }

    @Then("the library contains {int} book(s)")
    fun theLibraryContainsBooks(count: Int) {
        assertEquals(count, World.books.list().size)
    }

    @Then("the library contains {string}")
    fun theLibraryContainsTitle(title: String) {
        assertTrue(World.books.list().any { it.title == title }, "no book titled $title")
    }

    @Then("the book title is {string}")
    fun theBookTitleIs(title: String) {
        assertEquals(title, World.currentBook().title)
    }

    @Then("the book author is {string}")
    fun theBookAuthorIs(author: String) {
        assertEquals(author, World.currentBook().author)
    }

    @Then("the book author is empty")
    fun theBookAuthorIsEmpty() {
        assertEquals("", World.currentBook().author)
    }
}
