package app.leggio.test

import android.content.Context
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import app.leggio.core.model.ReadingStatus
import org.junit.Before
import org.junit.Test

class US103BrowseUiTest : LeggioUiTest() {
    @Before
    fun libraryOfFourBooks() {
        // Background: Given the library contains these books:
        seedBook("Dracula", "Bram Stoker", "2026-11-02", "2026-12-10", ReadingStatus.READING, 0.3)
        seedBook("Emma", "Jane Austen", "2026-11-20")
        seedBook("Il caffè di Sindona", "Corrado Stajano", "2026-10-15", "2026-11-30", ReadingStatus.FINISHED, 1.0)
        seedBook("Frankenstein", "Mary Shelley", "2026-12-01", "2026-12-12", ReadingStatus.READING, 0.6)
    }

    /** Scenario: The grid shows cover, title, author and progress */
    @Test
    fun theGridShowsCoverTitleAuthorAndProgress() {
        // When I open the library screen
        launch()
        waitForTag("library-grid")

        // Then each book shows its cover, title and author
        for (book in container.data.books.list()) {
            waitForTag("book-card-${book.id}")
            check(tagExists("book-cover-${book.id}")) { "no cover for ${book.title}" }
            check(cardHasText(book.id, book.title)) { "no title on the card of ${book.title}" }
            check(cardHasText(book.id, book.author)) { "no author on the card of ${book.title}" }
        }
        // And each book that has been opened shows a progress bar
        for (title in listOf("Dracula", "Il caffè di Sindona", "Frankenstein")) {
            check(tagExists("book-progress-${bookByTitle(title).id}")) { "no progress bar for $title" }
        }
        check(!tagExists("book-progress-${bookByTitle("Emma").id}")) { "Emma was never opened but shows a progress bar" }
    }

    /** Scenario: An empty library explains what to do */
    @Test
    fun anEmptyLibraryExplainsWhatToDo() {
        // Given the library is empty
        container.data.database.clearAllTables()
        container.bootstrap.start()
        // When I open the library screen
        launch()
        // Then I see the message "Your library is empty. Import an EPUB or PDF to start."
        waitForTag("library-empty-message")
        waitForText("Your library is empty. Import an EPUB or PDF to start.")
        // And I see the "Import" button
        waitForTag("import-button")
    }

    /** Scenario: A search with no results says so */
    @Test
    fun aSearchWithNoResultsSaysSo() {
        launch()
        waitForTag("library-grid")
        // When I search for "tolkien"
        compose.onNodeWithTag("search-field", useUnmergedTree = true).performTextInput("tolkien")
        // Then I see the message "No books match \"tolkien\""
        waitForTag("search-empty-message")
        waitForText("No books match \"tolkien\"")
    }

    /** Scenario: The chosen sort order is remembered */
    @Test
    fun theChosenSortOrderIsRemembered() {
        launch()
        waitForTag("library-grid")
        // Given I sort by "title"
        clickTag("sort-button")
        clickTag("sort-option-title")
        val byTitle = listOf("Dracula", "Emma", "Frankenstein", "Il caffè di Sindona")
        eventually("sorted by title") { cardTitlesInOrder() == byTitle }

        // When I close and reopen Leggio
        closeActivity()
        launch()
        waitForTag("library-grid")

        // Then the library is sorted by "title"
        eventually("still sorted by title after reopening") { cardTitlesInOrder() == byTitle }
        val saved = targetContext.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("library_sort", null)
        check(saved == "title") { "SharedPreferences ui/library_sort was $saved" }
    }
}
