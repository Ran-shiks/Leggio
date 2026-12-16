package app.leggio.core.steps

import app.leggio.core.model.BookSource
import app.leggio.core.model.Message
import app.leggio.core.support.TestFiles
import app.leggio.core.support.World
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

class ImportSteps {
    @Given("a valid EPUB file {string}")
    fun aValidEpubFile(name: String) = World.register(name)

    @Given("the valid files {string}, {string} and {string}")
    fun theValidFiles(
        a: String,
        b: String,
        c: String,
    ) = listOf(a, b, c).forEach { World.register(it) }

    @Given("the files {string}, {string} and {string}")
    fun theFiles(
        a: String,
        b: String,
        c: String,
    ) = listOf(a, b, c).forEach { World.register(it) }

    @Given("a file {string} that is not a valid EPUB")
    fun aFileThatIsNotAValidEpub(name: String) = World.register(name, "this is plain text, not a zip archive".toByteArray())

    @Given("{string} has exactly the same content as {string}")
    fun hasTheSameContentAs(
        copy: String,
        original: String,
    ) {
        World.register(copy, World.files.getValue(original))
    }

    @Given("the library contains a book imported from {string}")
    fun theLibraryContainsABookImportedFrom(name: String) {
        World.register(name)
        World.import(name)
    }

    @When("I import {string}")
    fun iImport(name: String) {
        World.import(name)
    }

    @When("I import the files together")
    fun iImportTheFilesTogether() {
        World.import(*World.files.keys.toTypedArray())
    }

    @When("I import a file named {string} with exactly the same content")
    fun iImportACopyNamed(name: String) {
        World.register(name, World.files.getValue(World.lastFileName))
        World.import(name)
    }

    @When("I import a different file that is also named {string}")
    fun iImportADifferentFileWithTheSameName(name: String) {
        val original = World.files.getValue(name)
        val different = TestFiles.pdf(title = "A different document", text = "other words entirely")
        assertTrue(!original.contentEquals(different))
        World.register(name, different)
        World.import(name)
    }

    @Then("the book file is stored in the app's private storage")
    fun theBookFileIsStored() {
        val book = World.currentBook()
        assertTrue(World.store.exists(book.filePath), "no file at ${book.filePath}")
        assertTrue(World.files.getValue(World.lastFileName).contentEquals(World.store.bytes(book.filePath)))
    }

    @Then("the book source is {string}")
    fun theBookSourceIs(source: String) {
        assertEquals(BookSource.valueOf(source.uppercase()), World.currentBook().source)
    }

    @Then("I see the summary {string}")
    fun iSeeTheSummary(expected: String) {
        assertEquals(expected, World.text(checkNotNull(World.lastReport).summary()))
    }

    @Then("the summary lists {string} as {string}")
    fun theSummaryListsAs(
        file: String,
        reason: String,
    ) {
        val skipped = checkNotNull(World.lastReport).skipped.firstOrNull { it.fileName == file }
        assertTrue(skipped != null, "$file is not listed as skipped")
        val key = "import.reason.${skipped!!.reason.name.lowercase()}"
        assertEquals(reason, World.text(Message(key)))
    }

    @Then("the import is skipped as a duplicate")
    fun theImportIsSkippedAsDuplicate() {
        val report = checkNotNull(World.lastReport)
        assertEquals(0, report.imported.size)
        assertEquals(
            listOf(app.leggio.core.service.SkipReason.DUPLICATE),
            report.skipped.map { it.reason },
        )
    }
}
