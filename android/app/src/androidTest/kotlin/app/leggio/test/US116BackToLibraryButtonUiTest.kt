package app.leggio.test

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import org.junit.Test

class US116BackToLibraryButtonUiTest : LeggioUiTest() {
    private fun progression(bookId: String) = container.reading.state(bookId)?.progression

    private fun buttonVisible() =
        compose
            .onAllNodes(hasTestTag("reader-back-library") and hasContentDescription("Back to library"), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun openDraculaWithBarsHidden(): String {
        val dracula = seedBook("Dracula", "Bram Stoker")
        launch()
        waitForTag("book-card-${dracula.id}")
        openFromLibrary("Dracula")
        // The bars are hidden at start: the top bar's own back button is not shown.
        check(!tagExists("reader-back")) { "the bars are expected to be hidden at start" }
        return dracula.id
    }

    /** Scenario: The button is visible without opening any bar */
    @Test
    fun theButtonIsVisibleWithoutOpeningAnyBar() {
        openDraculaWithBarsHidden()
        eventually("the 'Back to library' button is visible") { buttonVisible() }
    }

    /** Scenario: The button returns to the library */
    @Test
    fun theButtonReturnsToTheLibrary() {
        val id = openDraculaWithBarsHidden()
        repeat(4) {
            readerNextPageButton()
            Thread.sleep(250)
        }
        eventually("a position is saved") { (progression(id) ?: 0.0) > 0.0 }
        Thread.sleep(1500)
        val before = checkNotNull(progression(id))

        clickTag("reader-back-library")

        waitForTag("library-screen")
        eventually("the reader is closed") { !tagExists("reader-screen") }
        val after = checkNotNull(progression(id))
        check(after >= before - 0.001 && after > 0.0) { "position lost: $before -> $after" }
    }

    /** Scenario: The button does not cover the text or block page turning */
    @Test
    fun theButtonDoesNotBlockPageTurning() {
        val id = openDraculaWithBarsHidden()
        Thread.sleep(1500)
        val start = progression(id) ?: 0.0
        val w = device.displayWidth
        val h = device.displayHeight
        device.click(w - w / 20, h / 2)
        eventually("the saved position moved forward") { (progression(id) ?: 0.0) > start }
        eventually("the 'Back to library' button is still visible") { buttonVisible() }
    }
}
