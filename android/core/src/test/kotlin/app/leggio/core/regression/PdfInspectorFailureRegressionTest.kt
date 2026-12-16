package app.leggio.core.regression

import app.leggio.core.support.TestFiles
import org.junit.jupiter.api.Test

/** Review finding: a PdfInspector that throws a RuntimeException must yield Skipped(DAMAGED), not crash the batch. */
class PdfInspectorFailureRegressionTest {
    private val pdf = TestFiles.pdf(title = "T", author = "A", text = "hello")

    @Test
    fun `inspect throwing runtime exception is damaged`() {
        val rig = Rig(pdf = ThrowingPdf({ IllegalStateException("pdfbox blew up") }))
        rig.assertDamagedAndEmpty(rig.import("a.pdf", pdf))
    }

    @Test
    fun `render throwing runtime exception is damaged`() {
        val rig = Rig(pdf = ThrowingPdf({ RuntimeException("renderer blew up") }, inspectThrows = false))
        rig.assertDamagedAndEmpty(rig.import("a.pdf", pdf))
    }
}
