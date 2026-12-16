package app.leggio.data.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.leggio.core.port.PdfInfo
import app.leggio.core.port.PdfInspector
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

class AndroidPdfInspector(
    private val context: Context,
) : PdfInspector {
    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    override fun inspect(content: InputStream): PdfInfo? {
        val tmp = File.createTempFile("inspect", ".pdf", context.cacheDir)
        return try {
            tmp.outputStream().use { content.copyTo(it) }
            PDDocument.load(tmp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val info = doc.documentInformation
                val pages = doc.numberOfPages
                PdfInfo(
                    title = info?.title?.takeIf { it.isNotBlank() },
                    author = info?.author?.takeIf { it.isNotBlank() },
                    hasText = hasText(doc, pages),
                    pageCount = pages,
                )
            }
        } catch (e: Exception) {
            null
        } finally {
            tmp.delete()
        }
    }

    private fun hasText(
        doc: PDDocument,
        pages: Int,
    ): Boolean {
        val stripper = PDFTextStripper()
        for (page in 1..minOf(pages, TEXT_PROBE_PAGES)) {
            stripper.startPage = page
            stripper.endPage = page
            if (stripper.getText(doc).isNotBlank()) return true
        }
        return false
    }

    override fun renderFirstPage(content: InputStream): ByteArray? {
        val tmp = File.createTempFile("cover", ".pdf", context.cacheDir)
        return try {
            tmp.outputStream().use { content.copyTo(it) }
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    if (renderer.pageCount == 0) return null
                    renderer.openPage(0).use { page -> jpeg(page) }
                }
            }
        } catch (e: Exception) {
            null
        } finally {
            tmp.delete()
        }
    }

    private fun jpeg(page: PdfRenderer.Page): ByteArray {
        val width = COVER_WIDTH
        val height = maxOf(1, (width.toLong() * page.height / page.width).toInt())
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(bitmap).drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val TEXT_PROBE_PAGES = 10
        const val COVER_WIDTH = 600
        const val JPEG_QUALITY = 85
    }
}
