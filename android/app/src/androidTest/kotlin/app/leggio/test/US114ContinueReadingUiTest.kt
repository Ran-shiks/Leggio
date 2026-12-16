package app.leggio.test

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import app.leggio.core.model.ReadingStatus
import org.junit.Test

/** US-1.14. Seams: tags `continue-card-<bookId>`, `continue-progress-<bookId>`, text "Continue reading" and button "Continue". */
class US114ContinueReadingUiTest : LeggioUiTest() {
    private fun rowShown() = compose.onAllNodes(hasText("Continue reading"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun cardIdsInOrder(): List<String> =
        compose
            .onAllNodes(
                SemanticsMatcher(
                    "continue card",
                ) { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("continue-card-") == true },
                useUnmergedTree = true,
            ).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.left }
            .map { it.config[SemanticsProperties.TestTag].removePrefix("continue-card-") }

    private fun openLibrary() {
        launch()
        waitForTag("library-screen")
        waitForTag("library-grid")
    }

    /** Scenario: The row shows the books being read, most recent first */
    @Test
    fun theRowShowsTheBooksBeingReadMostRecentFirst() {
        // Given "Dracula" was last read on 2026-12-14 and "Emma" on 2026-12-10, both "reading"
        val emma = seedBook("Emma", lastRead = "2026-12-10", status = ReadingStatus.READING, progression = 0.2)
        val dracula = seedBook("Dracula", lastRead = "2026-12-14", status = ReadingStatus.READING, progression = 0.42)
        // When I open the library
        openLibrary()
        // Then the "Continue reading" row shows "Dracula" then "Emma"
        waitForText("Continue reading")
        eventually("the row lists Dracula then Emma") { cardIdsInOrder() == listOf(dracula.id, emma.id) }
        // And each card shows the progress and a "Continue" button
        for (book in listOf(dracula, emma)) {
            check(tagExists("continue-progress-${book.id}")) { "no progress on the card of ${book.title}" }
            val button = hasText("Continue") and hasAnyAncestor(hasTestTag("continue-card-${book.id}"))
            check(compose.onAllNodes(button, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
                "no \"Continue\" button on the card of ${book.title}"
            }
        }
        check(compose.onAllNodes(hasText("42%", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            "Dracula's progress text (42%) is not shown"
        }
    }

    /** Scenario: The row shows at most 5 books */
    @Test
    fun theRowShowsAtMostFiveBooks() {
        // Given 7 books have status "reading"
        for (n in 1..7) seedBook("Book $n", lastRead = "2026-12-0$n", status = ReadingStatus.READING, progression = 0.1 * n)
        // When I open the library
        openLibrary()
        // Then the "Continue reading" row shows 5 books
        waitForText("Continue reading")
        eventually("the row has 5 cards") { cardIdsInOrder().size == 5 }
    }

    /** Scenario: The row is hidden when it would be empty or while searching */
    @Test
    fun theRowIsHiddenWhenEmptyOrWhileSearching() {
        // Given no book has status "reading"
        seedBook("Emma")
        // When I open the library
        openLibrary()
        // Then there is no "Continue reading" row
        check(!rowShown() && cardIdsInOrder().isEmpty()) { "the row is shown although no book is being read" }

        // Given "Dracula" has status "reading"
        closeActivity()
        seedBook("Dracula", lastRead = "2026-12-14", status = ReadingStatus.READING, progression = 0.3)
        openLibrary()
        waitForText("Continue reading")
        // When I search for "emma"
        compose.onNodeWithTag("search-field", useUnmergedTree = true).performTextInput("emma")
        eventually("only Emma is listed") { cardTitlesInOrder() == listOf("Emma") }
        // Then there is no "Continue reading" row
        check(!rowShown() && cardIdsInOrder().isEmpty()) { "the row is still shown while searching" }
    }
}
