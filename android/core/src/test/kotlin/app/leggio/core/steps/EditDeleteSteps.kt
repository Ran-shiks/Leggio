package app.leggio.core.steps

import app.leggio.core.model.Outcome
import app.leggio.core.model.ReadingStatus
import app.leggio.core.service.LibraryQuery
import app.leggio.core.support.TestFiles
import app.leggio.core.support.World
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

class EditDeleteSteps {
    private var storedPaths: List<String> = emptyList()

    // ------------------------------------------------------------ US-1.05

    @Given("the library contains a book with title {string} and no author")
    fun theLibraryContainsABookWithTitleAndNoAuthor(title: String) {
        val bytes = TestFiles.pdf(title = title, text = "scanned words")
        World.register("$title.pdf", bytes)
        World.seedBook(title, bytes = bytes)
    }

    @Given("I changed the title to {string}")
    fun iChangedTheTitleTo(title: String) {
        val book = World.currentBook()
        val outcome = World.editor.changeDetails(book.id, title, book.author)
        check(outcome is Outcome.Ok) { "the edit was refused" }
    }

    @When("I change the title to {string} and the author to {string}")
    fun iChangeTitleAndAuthor(
        title: String,
        author: String,
    ) {
        World.acted = true
        report(World.editor.changeDetails(World.currentBook().id, title, author))
    }

    @When("I change the title to {string}")
    fun iChangeTheTitle(title: String) {
        World.acted = true
        val book = World.currentBook()
        report(World.editor.changeDetails(book.id, title, book.author))
    }

    @Then("searching for {string} finds the book")
    fun searchingFindsTheBook(text: String) {
        val found = World.library.query(LibraryQuery(search = text)).map { it.book.id }
        assertEquals(listOf(World.currentBook().id), found)
    }

    @When("I import the same file again")
    fun iImportTheSameFileAgain() {
        World.import(World.lastFileName)
    }

    // ------------------------------------------------------------ US-1.06

    @Given("the library contains {string} on the shelf {string}")
    fun theLibraryContainsOnTheShelf(
        title: String,
        shelfName: String,
    ) {
        val bytes = TestFiles.named("${title.lowercase()}.epub")
        World.register("${title.lowercase()}.epub", bytes)
        World.seedBook(title, bytes = bytes, withCover = true)
        World.seedShelf(shelfName)
        World.putOnShelf(title, shelfName)
        storedPaths = listOfNotNull(World.currentBook().filePath, World.currentBook().coverPath)
    }

    @Given("I have read {string} up to {int}%")
    fun iHaveReadUpTo(
        title: String,
        percent: Int,
    ) {
        World.seedState(World.book(title), ReadingStatus.READING, percent / 100.0, World.clock.now())
    }

    @Given("I deleted {string}")
    fun iDeleted(title: String) {
        World.deleter.delete(World.book(title).id)
    }

    @When("I delete {string} and confirm")
    fun iDeleteAndConfirm(title: String) {
        World.acted = true
        World.deleter.delete(World.book(title).id)
    }

    @Then("the library does not contain {string}")
    fun theLibraryDoesNotContain(title: String) {
        assertTrue(World.books.list().none { it.title == title }, "$title is still in the library")
    }

    @Then("the book file and its cover are removed from the app's storage")
    fun theFilesAreRemoved() {
        assertEquals(2, storedPaths.size)
        storedPaths.forEach { assertFalse(World.store.exists(it), "$it is still stored") }
    }

    @Then("the shelf {string} is empty")
    fun theShelfIsEmpty(name: String) {
        val shelf = World.shelf(name)
        assertEquals(emptyList<String>(), World.shelves.bookIds(shelf.id))
    }

    @Then("no reading position is left for {string}")
    fun noReadingPositionIsLeft(title: String) {
        val id = checkNotNull(World.currentBookId) { "no book was seeded for $title" }
        assertEquals(emptyList<Any>(), World.states.forBook(id))
        assertEquals(emptyList<String>(), World.shelves.shelfIds(id))
    }

    private fun report(outcome: Outcome<*>) {
        World.messages = if (outcome is Outcome.Failed) listOf(outcome.message) else emptyList()
    }
}
