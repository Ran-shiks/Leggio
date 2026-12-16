package app.leggio.core.steps

import app.leggio.core.model.ReadingStatus
import app.leggio.core.service.LibraryQuery
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.service.SortOrder
import app.leggio.core.support.World
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals

class ReadingSteps {
    /** Worded the same as a setup and as a check: before any action it sets up, afterwards it checks. */
    @Given("{string} has status {string}")
    fun hasStatus(
        title: String,
        status: String,
    ) {
        val expected = World.parseStatus(status)
        if (World.acted) {
            assertEquals(expected, World.statusOf(title))
            return
        }
        val book = World.ensureBook(title)
        when (expected) {
            ReadingStatus.TO_READ -> Unit
            ReadingStatus.READING -> World.seedState(book, expected, 0.2, World.day("2026-12-01"))
            ReadingStatus.FINISHED -> World.seedState(book, expected, 1.0, World.day("2026-12-01"))
        }
    }

    @Given("{string} has status {string} at {int}%")
    fun hasStatusAt(
        title: String,
        status: String,
        percent: Int,
    ) {
        World.seedState(World.ensureBook(title), World.parseStatus(status), percent / 100.0, World.day("2026-12-01"))
    }

    @Given("{string} was last read on {word}")
    fun wasLastReadOn(
        title: String,
        date: String,
    ) {
        World.seedState(World.ensureBook(title), ReadingStatus.READING, 0.3, World.day(date))
    }

    @When("I open {string}")
    fun iOpen(title: String) {
        World.acted = true
        World.reading.open(World.book(title).id)
    }

    @When("my reading position reaches {int}%")
    fun myPositionReaches(percent: Int) {
        World.acted = true
        val book = World.book("Dracula")
        val progression = percent / 100.0
        World.reading.savePosition(book.id, World.locator(progression), progression)
    }

    @When("I read {string} on {word} up to {int}%")
    fun iReadOnUpTo(
        title: String,
        date: String,
        percent: Int,
    ) {
        World.acted = true
        World.clock.time = World.day(date) + 12 * 3_600_000L
        val book = World.book(title)
        World.reading.open(book.id)
        World.reading.savePosition(book.id, World.locator(percent / 100.0), percent / 100.0)
    }

    @When("I set the status of {string} to {string}")
    fun iSetTheStatus(
        title: String,
        status: String,
    ) {
        World.acted = true
        World.reading.setStatus(World.book(title).id, World.parseStatus(status))
    }

    @Then("my reading position in {string} is still {int}%")
    fun myPositionIsStill(
        title: String,
        percent: Int,
    ) {
        val state = checkNotNull(World.states.get(OWNER_PROFILE_ID, World.book(title).id))
        assertEquals(percent / 100.0, state.progression, 1e-9)
        assertEquals(World.locator(percent / 100.0), state.locatorJson)
    }

    @Then("the progress bar of {string} in the library shows {int}%")
    fun theProgressBarShows(
        title: String,
        percent: Int,
    ) {
        val entry = World.library.query(LibraryQuery()).first { it.book.title == title }
        assertEquals(percent / 100.0, checkNotNull(entry.state).progression, 1e-9)
    }

    @Then("{string} comes first when sorting by {string}")
    fun comesFirstWhenSorting(
        title: String,
        order: String,
    ) {
        assertEquals("last read", order)
        val first = World.library.query(LibraryQuery(sort = SortOrder.LAST_READ)).first()
        assertEquals(title, first.book.title)
    }
}
