package app.leggio.core.regression

import app.leggio.core.port.BookRepository
import app.leggio.core.port.PdfInfo
import app.leggio.core.port.PdfInspector
import app.leggio.core.service.ImportCandidate
import app.leggio.core.service.ImportResult
import app.leggio.core.service.ImportService
import app.leggio.core.service.SkipReason
import app.leggio.core.support.FakeBookFileStore
import app.leggio.core.support.FakeBookRepository
import app.leggio.core.support.FakeClock
import app.leggio.core.support.FakeIdGenerator
import app.leggio.core.support.FakePdfInspector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A throwaway import pipeline over the in-memory fakes. */
class Rig(
    val books: BookRepository = FakeBookRepository(),
    pdf: PdfInspector = FakePdfInspector(),
) {
    val store = FakeBookFileStore()
    private val service = ImportService(books, store, pdf, FakeClock(), FakeIdGenerator())

    fun import(
        name: String,
        bytes: ByteArray,
    ): ImportResult = service.import(listOf(ImportCandidate(name) { bytes.inputStream() })).results.single()

    fun importFile(
        name: String,
        file: File,
    ): ImportResult = service.import(listOf(ImportCandidate(name) { file.inputStream() as InputStream })).results.single()

    /** Skipped(DAMAGED), nothing stored and nothing in the library. */
    fun assertDamagedAndEmpty(result: ImportResult) {
        assertSkipped(result, SkipReason.DAMAGED)
        assertTrue(books.list().isEmpty(), "library must stay empty, has ${books.list()}")
    }

    fun assertSkipped(
        result: ImportResult,
        reason: SkipReason,
    ) {
        assertTrue(result is ImportResult.Skipped, "expected Skipped($reason) but got $result")
        assertEquals(reason, (result as ImportResult.Skipped).reason)
        assertTrue(store.paths().isEmpty(), "store must stay empty, has ${store.paths()}")
    }
}

object Zips {
    const val CONTAINER =
        """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">""" +
            """<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""

    fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun epub(opf: ByteArray): ByteArray = zip("META-INF/container.xml" to CONTAINER.toByteArray(), "OEBPS/content.opf" to opf)
}

class ThrowingPdf(
    private val failure: () -> Throwable,
    private val inspectThrows: Boolean = true,
) : PdfInspector {
    private val real = FakePdfInspector()

    override fun inspect(content: InputStream): PdfInfo? = if (inspectThrows) throw failure() else real.inspect(content)

    override fun renderFirstPage(content: InputStream): ByteArray? = throw failure()
}
