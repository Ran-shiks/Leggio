package app.leggio.core.steps

import app.leggio.core.model.Outcome
import app.leggio.core.support.World
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

class ShelfSteps {
    @Given("the library contains the books {string}, {string} and {string}")
    fun theLibraryContainsTheBooks(
        a: String,
        b: String,
        c: String,
    ) {
        listOf(a, b, c).forEach { World.seedBook(it) }
    }

    @Given("the shelf {string} exists")
    fun theShelfExists(name: String) {
        World.seedShelf(name)
    }

    @Given("the shelves {string} and {string} exist")
    fun theTwoShelvesExist(
        a: String,
        b: String,
    ) {
        listOf(a, b).forEach { World.seedShelf(it) }
    }

    @Given("the shelves {string}, {string} and {string} exist in this order")
    fun theThreeShelvesExistInOrder(
        a: String,
        b: String,
        c: String,
    ) {
        listOf(a, b, c).forEach { World.seedShelf(it) }
    }

    /** Worded the same as a setup and as a check: before any action it sets up, afterwards it checks. */
    @Given("the shelf {string} contains {string}")
    fun theShelfContains(
        shelfName: String,
        bookTitle: String,
    ) {
        if (!World.acted) {
            if (World.shelves.list().none { it.name == shelfName }) World.seedShelf(shelfName)
            World.putOnShelf(bookTitle, shelfName)
        } else {
            val shelf = World.shelfService.list().first { it.name == shelfName }
            val titles = World.shelfService.bookIds(shelf.id).map { World.books.get(it)!!.title }
            assertTrue(bookTitle in titles, "shelf $shelfName holds $titles")
        }
    }

    @Given("the shelf {string} contains {string} and {string}")
    fun theShelfContainsTwo(
        shelfName: String,
        a: String,
        b: String,
    ) {
        World.seedShelf(shelfName)
        World.putOnShelf(a, shelfName)
        World.putOnShelf(b, shelfName)
    }

    @When("I create the shelf {string}")
    fun iCreateTheShelf(name: String) {
        World.acted = true
        report(World.shelfService.create(name))
    }

    @When("I rename the shelf {string} to {string}")
    fun iRenameTheShelf(
        old: String,
        new: String,
    ) {
        World.acted = true
        report(World.shelfService.rename(World.shelf(old).id, new))
    }

    @When("I put {string} on the shelves {string} and {string}")
    fun iPutOnTheShelves(
        title: String,
        a: String,
        b: String,
    ) {
        World.acted = true
        World.shelfService.setBookShelves(World.book(title).id, listOf(World.shelf(a).id, World.shelf(b).id))
    }

    @When("I remove {string} from the shelf {string}")
    fun iRemoveFromTheShelf(
        title: String,
        shelfName: String,
    ) {
        World.acted = true
        World.shelfService.removeFromShelf(World.book(title).id, World.shelf(shelfName).id)
    }

    @When("I delete the shelf {string}")
    fun iDeleteTheShelf(name: String) {
        World.acted = true
        World.shelfService.delete(World.shelf(name).id)
    }

    @When("I move {string} to the first position")
    fun iMoveToTheFirstPosition(name: String) {
        World.acted = true
        World.shelfService.move(World.shelf(name).id, 0)
    }

    @Then("the shelves are {string}")
    fun theShelvesAre(names: String) {
        assertEquals(names.split(", "), World.shelfService.list().map { it.name })
    }

    @Then("there are no shelves")
    fun thereAreNoShelves() {
        assertEquals(emptyList<String>(), World.shelfService.list().map { it.name })
    }

    @Then("the library still contains {string}")
    fun theLibraryStillContains(title: String) {
        assertTrue(World.books.list().any { it.title == title }, "no book titled $title")
    }

    private fun report(outcome: Outcome<*>) {
        World.messages = if (outcome is Outcome.Failed) listOf(outcome.message) else emptyList()
    }
}
