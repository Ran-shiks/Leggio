package app.leggio.test

import org.junit.Test

class US109PositionUiTest : LeggioUiTest() {
    /** Scenario: The position survives the app being closed by the system */
    @Test
    fun thePositionSurvivesTheAppBeingClosedByTheSystem() {
        // Given I am reading "Dracula" at 35%
        val dracula = seedBook("Dracula", "Bram Stoker")
        launch()
        waitForTag("book-card-${dracula.id}")
        openFromLibrary("Dracula")
        var turns = 0
        while (true) {
            val percent = checkNotNull(readerPercent()) { "the reader shows no percentage" }
            check(percent <= 36) { "went past 35%: $percent%" }
            if (percent >= 34) break
            check(++turns < 400) { "could not reach 35%: stuck at $percent%" }
            readerNextPageButton()
            Thread.sleep(250)
        }
        eventually("the position is saved") { (container.reading.state(dracula.id)?.progression ?: 0.0) >= 0.33 }

        // When Android closes Leggio in the background
        // (the in-memory database lives in the test process, so the activity is destroyed and the state must come from it)
        device.pressHome()
        closeActivity()
        // And I open "Dracula" again
        launch()
        waitForTag("book-card-${dracula.id}")
        openFromLibrary("Dracula")

        // Then the progress reads between 34% and 36%
        eventually("the progress is between 34% and 36%") { readerPercent() in 34..36 }
    }
}
