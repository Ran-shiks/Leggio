package app.leggio.test

import androidx.compose.ui.test.hasText
import org.junit.Test

class US210DeleteWithAnnotationsUiTest : T2UiTest() {
    /** Scenario: The confirmation shows the counts */
    @Test
    fun theConfirmationShowsTheCounts() {
        // Given "Dracula" has 34 highlights and 12 notes
        val dracula = seedBook("Dracula", "Bram Stoker")
        seedHighlights(dracula.id, highlights = 34, notes = 12)
        launch()
        waitForTag("book-card-${dracula.id}")

        // When I choose "Delete" on "Dracula"
        clickTag("book-menu-${dracula.id}")
        clickTag("menu-delete")

        // Then I see "34 highlights and 12 notes will be deleted"
        waitForText("34 highlights and 12 notes will be deleted")
        // And I see the buttons "Export annotations first", "Delete" and "Cancel"
        waitForTag("delete-export-first")
        waitForTag("delete-confirm")
        waitForTag("delete-cancel")
        check(tagShowsText("delete-export-first", "Export annotations first")) { "export button text" }
        check(tagShowsText("delete-confirm", "Delete")) { "delete button text" }
        check(tagShowsText("delete-cancel", "Cancel")) { "cancel button text" }
    }

    /** Scenario: Export before deleting */
    @Test
    fun exportBeforeDeleting() {
        // Given the delete confirmation for "Dracula" is open
        val dracula = seedBook("Dracula", "Bram Stoker")
        seedHighlights(dracula.id, highlights = 34, notes = 12)
        launch()
        waitForTag("book-card-${dracula.id}")
        stubShareSheet()
        clickTag("book-menu-${dracula.id}")
        clickTag("menu-delete")
        waitForTag("delete-confirm")

        // When I tap "Export annotations first"
        clickTag("delete-export-first")

        // Then the share sheet opens with "Dracula - annotations.md"
        assertShareSheetOpenedWith("Dracula - annotations.md")
        // And after sharing I return to the delete confirmation
        // (the stubbed share sheet finishes at once with RESULT_OK, as when the user shares and comes back)
        waitForTag("delete-confirm")
        waitForText("34 highlights and 12 notes will be deleted")
        check(container.data.books.get(dracula.id) != null) { "exporting must not delete the book" }
    }

    /** Scenario: A book without annotations uses the simple confirmation */
    @Test
    fun aBookWithoutAnnotationsUsesTheSimpleConfirmation() {
        // Given "Emma" has no annotations
        val emma = seedBook("Emma", "Jane Austen")
        launch()
        waitForTag("book-card-${emma.id}")

        // When I choose "Delete" on "Emma"
        clickTag("book-menu-${emma.id}")
        clickTag("menu-delete")

        // Then I see "Delete "Emma"?" without counts
        waitForText("Delete \"Emma\"?")
        waitForTag("delete-confirm")
        waitForTag("delete-cancel")
        check(!tagExists("delete-export-first")) { "no export button without annotations" }
        check(
            compose.onAllNodes(hasText("will be deleted", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
        ) { "counts must not be shown for a book without annotations" }
    }
}
