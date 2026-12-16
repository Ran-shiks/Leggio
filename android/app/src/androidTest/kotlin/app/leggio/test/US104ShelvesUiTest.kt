package app.leggio.test

import app.leggio.core.model.Outcome
import org.junit.Test

class US104ShelvesUiTest : LeggioUiTest() {
    /** Scenario: Show only the books of one shelf */
    @Test
    fun showOnlyTheBooksOfOneShelf() {
        // Background: Given the library contains the books "Dracula", "Emma" and "Calculus I"
        val dracula = seedBook("Dracula", "Bram Stoker")
        val emma = seedBook("Emma", "Jane Austen")
        val calculus = seedBook("Calculus I", "Anna Rossi")
        // Given the shelf "Study" contains "Calculus I"
        val shelf = (container.shelves.create("Study") as Outcome.Ok).value
        container.shelves.setBookShelves(calculus.id, listOf(shelf.id))
        launch()
        waitForTag("library-grid")
        waitForTag("book-card-${dracula.id}")

        // When I select the shelf "Study" in the library
        clickTag("shelf-chip-${shelf.id}")

        // Then the library grid shows only "Calculus I"
        waitForTag("book-card-${calculus.id}")
        eventually("only Calculus I is shown") { !tagExists("book-card-${dracula.id}") && !tagExists("book-card-${emma.id}") }
    }
}
