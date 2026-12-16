package app.leggio.core.steps

import app.leggio.core.service.CoverQuality
import app.leggio.core.service.ImportService
import app.leggio.core.support.RegisteredPixels
import app.leggio.core.support.TestFiles
import app.leggio.core.support.World
import io.cucumber.java.en.Given

/** US-1.13 (domain). The other steps ("I import it", "the book has no cover file", ...) are the US-1.02 ones. */
class BlankCoverSteps {
    @Given("a PDF whose first page is at least 98% one single colour")
    fun aPdfWithABlankFirstPage() = useRendering("blank-first-page.pdf", "Blank Opening", RegisteredPixels.blankPage())

    @Given("a PDF whose first page has a picture and text")
    fun aPdfWithPictureAndText() = useRendering("picture-and-text.pdf", "Picture And Text", RegisteredPixels.pictureAndText())

    private fun useRendering(
        file: String,
        title: String,
        pixels: IntArray,
    ) {
        val bytes = TestFiles.fixture(file) ?: TestFiles.pdf(title = title, text = "words", pages = 2)
        val decoder = RegisteredPixels().also { it.register(bytes, pixels) }
        val quality = CoverQuality(decoder)
        World.importService = ImportService(World.books, World.store, World.pdf, World.clock, World.ids, coverQuality = quality)
        World.register(file, bytes)
    }
}
