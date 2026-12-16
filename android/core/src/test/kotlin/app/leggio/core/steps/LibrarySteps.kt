package app.leggio.core.steps

import app.leggio.core.model.ReadingStatus
import app.leggio.core.service.SortOrder
import app.leggio.core.support.World
import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals

class LibrarySteps {
    @Given("the library contains these books:")
    fun theLibraryContainsTheseBooks(table: DataTable) {
        table.asMaps().forEach { row ->
            val book =
                World.seedBook(
                    row.getValue("title").orEmpty(),
                    row.getValue("author").orEmpty(),
                    World.day(row.getValue("added").orEmpty()),
                )
            val lastRead = row["last read"].orEmpty().trim()
            val status = World.parseStatus(row.getValue("status").orEmpty())
            if (lastRead.isNotEmpty() || status != ReadingStatus.TO_READ) {
                val progression = if (status == ReadingStatus.FINISHED) 1.0 else 0.4
                World.seedState(book, status, progression, if (lastRead.isEmpty()) null else World.day(lastRead))
            }
        }
    }

    @When("I search for {string}")
    fun iSearchFor(text: String) = run { World.query = World.query.copy(search = text) }

    @When("I apply the filter {string}")
    fun iApplyTheFilter(filter: String) = run { World.query = World.query.copy(status = World.parseStatus(filter)) }

    @When("I sort by {string}")
    fun iSortBy(order: String) {
        val sort =
            when (order) {
                "last read" -> SortOrder.LAST_READ
                "title" -> SortOrder.TITLE
                "author" -> SortOrder.AUTHOR
                "date added" -> SortOrder.DATE_ADDED
                else -> error("unknown sort order $order")
            }
        World.query = World.query.copy(sort = sort)
    }

    @Then("the results are {string}")
    fun theResultsAre(titles: String) {
        val shown = World.library.query(World.query).map { it.book.title }
        assertEquals(titles.split(", ").sorted(), shown.sorted())
    }

    @Then("the books are in this order: {string}")
    fun theBooksAreInThisOrder(titles: String) {
        assertEquals(titles.split(", "), World.library.query(World.query).map { it.book.title })
    }
}
