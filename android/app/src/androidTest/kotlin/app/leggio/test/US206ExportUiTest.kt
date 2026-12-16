package app.leggio.test

import org.junit.Test

class US206ExportUiTest : T2UiTest() {
    /** Scenario: Share the export from the phone */
    @Test
    fun shareTheExportFromThePhone() {
        // Given the library contains "Dracula" (with some annotations, so the export is not empty)
        val dracula = seedBook("Dracula", "Bram Stoker")
        seedHighlights(dracula.id, highlights = 3, notes = 1)
        launch()
        waitForTag("book-card-${dracula.id}")
        stubShareSheet()

        // When I choose "Export annotations" for "Dracula"
        clickTag("book-menu-${dracula.id}")
        clickTag("menu-export-annotations")

        // Then the Android share sheet opens with the file "Dracula - annotations.md"
        assertShareSheetOpenedWith("Dracula - annotations.md")
    }
}
