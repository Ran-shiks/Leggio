package app.leggio.test

import org.junit.Test

class US108ReadUiTest : LeggioUiTest() {
    private fun progression(bookId: String) = container.reading.state(bookId)?.progression

    /** Scenario: Tap and swipe turn the page */
    @Test
    fun tapAndSwipeTurnThePage() {
        // Given I am reading "Dracula" in the app
        val dracula = seedBook("Dracula", "Bram Stoker")
        launch()
        waitForTag("book-card-${dracula.id}")
        openFromLibrary("Dracula")
        Thread.sleep(1500)
        val start = progression(dracula.id) ?: 0.0

        // When I tap the right edge of the screen
        val w = device.displayWidth
        val h = device.displayHeight
        device.click(w - w / 20, h / 2)
        // Then the reader shows the next page (the position saved by the reader moves forward)
        eventually("the saved position moved forward") { (progression(dracula.id) ?: 0.0) > start }
        val afterTap = checkNotNull(progression(dracula.id))

        // When I swipe from left to right
        device.swipe(w / 5, h / 2, w * 4 / 5, h / 2, 12)
        // Then the reader shows the previous page
        eventually("the saved position moved back") { (progression(dracula.id) ?: 1.0) < afterTap }
    }

    /** Scenario: Back returns to the library */
    @Test
    fun backReturnsToTheLibrary() {
        // Given I am reading "Dracula" in the app
        val dracula = seedBook("Dracula", "Bram Stoker")
        launch()
        waitForTag("book-card-${dracula.id}")
        openFromLibrary("Dracula")
        // When I press Back
        device.pressBack()
        // Then I see the library screen
        waitForTag("library-screen")
        eventually("the reader is closed") { !tagExists("reader-screen") }
    }
}
