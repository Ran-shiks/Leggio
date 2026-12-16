package app.leggio.core.steps

import app.leggio.core.service.LibraryQuery
import app.leggio.core.support.FakePdfInspector
import app.leggio.core.support.TestFiles
import app.leggio.core.support.World
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import javax.imageio.ImageIO

class MetadataSteps {
    @Given("an EPUB file whose metadata has title {string} and author {string}")
    fun anEpubWithTitleAndAuthor(
        title: String,
        author: String,
    ) = World.register("metadata.epub", TestFiles.epub(title, listOf(author)))

    @Given("an EPUB file whose metadata has the authors {string} and {string}")
    fun anEpubWithTwoAuthors(
        first: String,
        second: String,
    ) = World.register("authors.epub", TestFiles.epub("Good Omens", listOf(first, second)))

    @Given("an EPUB file that declares a cover image")
    fun anEpubWithCover() = World.register("with-cover.epub", TestFiles.epub("Covered", listOf("A. Writer"), TestFiles.jpeg()))

    @Given("an EPUB file that declares no cover image")
    fun anEpubWithoutCover() = World.register("no-cover.epub", TestFiles.epub("Plain", listOf("A. Writer")))

    @Given("a PDF file whose metadata has title {string} and author {string}")
    fun aPdfWithTitleAndAuthor(
        title: String,
        author: String,
    ) = World.register("metadata.pdf", TestFiles.pdf(title, author, text = "words"))

    @Given("a PDF file named {string} with no title and no author in its metadata")
    fun aPdfWithoutMetadata(name: String) = World.register(name, TestFiles.pdf(text = "words"))

    @Given("a PDF file with {int} pages")
    fun aPdfWithPages(pages: Int) = World.register("pages.pdf", TestFiles.pdf("Paged", "A. Writer", "words", pages))

    @Given("a PDF file {string} that contains selectable text")
    fun aPdfWithText(name: String) =
        World.register(
            name,
            TestFiles.fixture(name) ?: TestFiles.pdf("Article", "A. Writer", text = "selectable words"),
        )

    @Given("a PDF file {string} that contains only scanned images")
    fun aPdfWithoutText(name: String) =
        World.register(
            name,
            TestFiles.fixture(name) ?: TestFiles.pdf("Scan", "A. Writer", text = null, pages = 3),
        )

    @When("I import it")
    fun iImportIt() {
        World.import(World.lastFileName)
    }

    @Then("the book has a cover made from that image")
    fun theBookHasACover() {
        val path = checkNotNull(World.currentBook().coverPath) { "the book has no cover" }
        assertTrue(World.store.exists(path), "no cover file at $path")
        assertNotNull(ImageIO.read(World.store.bytes(path).inputStream()), "the cover is not an image")
    }

    @Then("the book has no cover file")
    fun theBookHasNoCoverFile() {
        assertNull(World.currentBook().coverPath)
        assertEquals(emptyList<String>(), World.store.paths().filter { it.startsWith("covers/") })
    }

    @Then("the library shows a placeholder cover with the book title")
    fun theLibraryShowsAPlaceholder() {
        val entry = World.library.query(LibraryQuery()).first { it.book.id == World.currentBook().id }
        assertNull(entry.book.coverPath)
        assertTrue(entry.book.title.isNotBlank(), "a placeholder needs a title to draw")
    }

    @Then("the book has a cover rendered from page 1")
    fun theBookHasAFirstPageCover() {
        val path = checkNotNull(World.currentBook().coverPath) { "the book has no cover" }
        val expected = FakePdfInspector().renderFirstPage(World.files.getValue(World.lastFileName).inputStream())
        assertTrue(expected!!.contentEquals(World.store.bytes(path)), "the cover is not the rendering of page 1")
    }

    @Then("the book is marked as {string}")
    fun theBookIsMarkedAs(mark: String) {
        val expected =
            when (mark) {
                "with text" -> true
                "without text" -> false
                else -> error("unknown mark $mark")
            }
        assertEquals(expected, World.currentBook().hasText)
    }
}
