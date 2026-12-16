package app.leggio.test

import app.leggio.core.model.Outcome
import app.leggio.core.model.ReadingStatus
import org.junit.Test

class US106DeleteUiTest : LeggioUiTest() {
    /** Scenario: Cancelling keeps the book */
    @Test
    fun cancellingKeepsTheBook() {
        // Background: Given the library contains "Dracula" on the shelf "Novels"
        val dracula = seedBook("Dracula", "Bram Stoker", lastRead = "2026-12-10", status = ReadingStatus.READING, progression = 0.3)
        val shelf = (container.shelves.create("Novels") as Outcome.Ok).value
        container.shelves.setBookShelves(dracula.id, listOf(shelf.id))
        // And I have read "Dracula" up to 30% (seeded above)
        launch()
        waitForTag("book-card-${dracula.id}")

        // When I choose "Delete" on "Dracula"
        clickTag("book-menu-${dracula.id}")
        clickTag("menu-delete")
        waitForTag("delete-confirm")
        // And I tap "Cancel" in the confirmation
        clickTag("delete-cancel")

        // Then the library contains "Dracula"
        eventually("the confirmation is closed") { !tagExists("delete-confirm") }
        waitForTag("book-card-${dracula.id}")
        check(container.data.books.get(dracula.id) != null) { "the book was deleted" }
        check(container.data.fileStore.exists(dracula.filePath)) { "the book file was deleted" }
    }
}
