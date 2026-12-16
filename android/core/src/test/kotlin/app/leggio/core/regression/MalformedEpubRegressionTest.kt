package app.leggio.core.regression

import app.leggio.core.service.ImportResult
import app.leggio.core.support.TestFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Review finding: malformed EPUB inputs must never throw out of ImportService.import; they are Skipped(DAMAGED). */
class MalformedEpubRegressionTest {
    private val rig = Rig()

    private fun opfWith(body: String) =
        """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf">$body</package>""".toByteArray()

    @Test
    fun `garbage container and opf xml is damaged`() {
        val bytes = Zips.zip("META-INF/container.xml" to "<<<not xml".toByteArray(), "OEBPS/content.opf" to "%%%".toByteArray())
        rig.assertDamagedAndEmpty(rig.import("a.epub", bytes))
    }

    @Test
    fun `valid container but garbage opf is damaged`() {
        rig.assertDamagedAndEmpty(rig.import("a.epub", Zips.epub("<<< garbage".toByteArray())))
    }

    @Test
    fun `empty opf is damaged`() {
        rig.assertDamagedAndEmpty(rig.import("a.epub", Zips.epub(ByteArray(0))))
    }

    @Test
    fun `opf without package root is damaged`() {
        rig.assertDamagedAndEmpty(rig.import("a.epub", Zips.epub("""<?xml version="1.0"?><notapackage/>""".toByteArray())))
    }

    @Test
    fun `title with nested markup is still imported with its text`() {
        // Coordinator decision: odd but readable books must not be rejected as damaged.
        val opf = opfWith("""<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>A <b>bold</b> title</dc:title></metadata>""")
        val result = rig.import("a.epub", Zips.epub(opf))
        val imported = result as? ImportResult.Imported ?: error("expected Imported, got $result")
        assertEquals("A bold title", imported.book.title)
    }

    @Test
    fun `cover href that is not a valid relative path imports the book without a cover`() {
        val opf =
            opfWith(
                """<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>T</dc:title></metadata>""" +
                    """<manifest><item id="c" href="a:b" media-type="image/jpeg" properties="cover-image"/></manifest>""",
            )
        val result = rig.import("a.epub", Zips.epub(opf))
        val imported = result as? ImportResult.Imported ?: error("expected Imported, got $result")
        assertNull(imported.book.coverPath)
    }

    @Test
    fun `zip with entries but no opf is damaged`() {
        val bytes = Zips.zip("META-INF/container.xml" to Zips.CONTAINER.toByteArray(), "other.txt" to "x".toByteArray())
        rig.assertDamagedAndEmpty(rig.import("a.epub", bytes))
    }

    @Test
    fun `zip with no container is damaged`() {
        rig.assertDamagedAndEmpty(rig.import("a.epub", Zips.zip("other.txt" to "x".toByteArray())))
    }

    @Test
    fun `truncated zip is damaged`() {
        val whole = TestFiles.epub("Valid", listOf("Someone"))
        rig.assertDamagedAndEmpty(rig.import("a.epub", whole.copyOf(whole.size / 2)))
    }

    @Test
    fun `random bytes with epub extension is damaged`() {
        rig.assertDamagedAndEmpty(rig.import("a.epub", ByteArray(2048) { (it * 31).toByte() }))
    }
}
