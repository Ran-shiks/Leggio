package app.leggio.test

import org.junit.Test

class US101ImportUiTest : LeggioUiTest() {
    /** Scenario: Import from the system file picker */
    @Test
    fun importFromTheSystemFilePicker() {
        // Background: Given the library is empty
        // Given I am on the library screen
        stubDocumentPicker("dracula.epub", "frankenstein.pdf")
        launch()
        waitForTag("library-screen")

        // When I tap "Import"
        clickTag("import-button")
        // And I choose "dracula.epub" and "frankenstein.pdf" in the system file picker (stubbed above)

        // Then the library grid shows "Dracula" and "Frankenstein"
        waitForTag("library-grid")
        waitForText("Dracula")
        waitForText("Frankenstein")
        val titles =
            container.data.books
                .list()
                .map { it.title }
        check(titles.containsAll(listOf("Dracula", "Frankenstein"))) { "books in the library: $titles" }
    }

    /** Scenario: Import from another app with Open with or Share */
    @Test
    fun importFromAnotherAppWithOpenWithOrShare() {
        // Background: Given the library is empty
        // Given another app shares the file "dracula.epub" with Leggio
        // When Leggio opens
        launch(shareIntent("dracula.epub"))

        // Then "Dracula" is added to the library
        eventually("Dracula is in the library") {
            container.data.books
                .list()
                .any { it.title == "Dracula" }
        }
        // And the library screen is shown with "Dracula" highlighted
        waitForTag("library-screen")
        val book = bookByTitle("Dracula")
        waitForTag("book-card-${book.id}")
        waitForText("Dracula")
        // the design notes: books added through Open with / Share carry the tag book-highlight-<id> on their card
        waitForTag("book-highlight-${book.id}")
    }
}
