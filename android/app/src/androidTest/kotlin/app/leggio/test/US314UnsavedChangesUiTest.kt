package app.leggio.test

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import org.junit.Test

/** US-3.14 (UI scenario). Seams: existing tags `settings-port`, `server-settings-button`; texts "Discard changes?", "Discard", "Keep editing". */
class US314UnsavedChangesUiTest : T3UiTest() {
    private fun shown(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Scenario: Unsaved changes are not lost by accident */
    @Test
    fun unsavedChangesAreNotLostByAccident() {
        launch()
        waitForTag("library-screen")
        openServerScreen()
        clickTag("server-settings-button")
        waitForTag("server-settings-screen")
        // Given I changed the port to 8090 without saving
        waitForTag("settings-port")
        compose.onNodeWithTag("settings-port", useUnmergedTree = true).performTextReplacement("8090")
        // When I press Back
        device.pressBack()
        // Then I see "Discard changes?" with "Discard" and "Keep editing"
        waitForText("Discard changes?")
        check(shown("Discard")) { "no \"Discard\" button" }
        check(shown("Keep editing")) { "no \"Keep editing\" button" }
    }
}
