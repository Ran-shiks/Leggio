package app.leggio.data

import android.graphics.BitmapFactory
import app.leggio.data.files.AndroidPdfInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfInspectorTest {
    private val inspector = AndroidPdfInspector(context)

    private fun inspect(name: String) = inspector.inspect(assetBytes(name).inputStream())

    @Test
    fun thinkingInSystemsHasMetadataTextAnd240Pages() {
        val info = inspect("thinking-in-systems.pdf")!!
        assertEquals("Thinking in Systems", info.title)
        assertEquals("Donella Meadows", info.author)
        assertEquals(240, info.pageCount)
        assertTrue(info.hasText)
    }

    @Test
    fun scannedPdfHasNoText() {
        val info = inspect("scanned.pdf")!!
        assertFalse(info.hasText)
        assertTrue(info.pageCount >= 1)
    }

    @Test
    fun pdfWithoutMetadataHasNullTitleAndAuthor() {
        val info = inspect("my_thesis_final.pdf")!!
        assertNull(info.title)
        assertNull(info.author)
    }

    @Test
    fun articleHasText() {
        val info = inspect("article.pdf")!!
        assertTrue(info.hasText)
        assertTrue(info.pageCount >= 1)
    }

    @Test
    fun nonPdfStreamReturnsNull() {
        assertNull(inspector.inspect("this is not a pdf at all".byteInputStream()))
        assertNull(inspector.inspect(assetBytes("dracula.epub").inputStream()))
        assertNull(inspector.inspect(ByteArray(0).inputStream()))
    }

    private fun assertDecodableJpeg(bytes: ByteArray?) {
        assertNotNull(bytes)
        bytes!!
        assertEquals(0xFF.toByte(), bytes[0])
        assertEquals(0xD8.toByte(), bytes[1])
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull("JPEG must decode", bmp)
        assertTrue(bmp.width > 0 && bmp.height > 0)
    }

    @Test
    fun renderFirstPageOfTwelvePagePdfIsJpeg() {
        assertDecodableJpeg(inspector.renderFirstPage(assetBytes("twelve-pages.pdf").inputStream()))
    }

    @Test
    fun renderFirstPageOfScannedPdfIsJpeg() {
        assertDecodableJpeg(inspector.renderFirstPage(assetBytes("scanned.pdf").inputStream()))
    }

    @Test
    fun renderFirstPageOfNonPdfReturnsNull() {
        assertNull(inspector.renderFirstPage("nope".byteInputStream()))
    }
}
