package app.leggio.core.support

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

/** Bytes of test books: generated fixtures when present, otherwise built here from the file name. */
object TestFiles {
    private val fixtureDir = File("../../features/fixtures/generated")

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** The generated fixture called [name] if it exists, otherwise a book built to match the file name. */
    fun fixture(name: String): ByteArray? = File(fixtureDir, name).takeIf { it.isFile }?.readBytes()

    fun named(name: String): ByteArray {
        fixture(name)?.let { return it }
        val base = name.substringBeforeLast('.')
        return when (name.substringAfterLast('.', "").lowercase()) {
            "epub" -> epub(title = base.replaceFirstChar { it.uppercase() }, authors = listOf("Author of $base"))
            "pdf" -> pdf(title = base.replaceFirstChar { it.uppercase() }, author = "Author of $base", text = "Text of $base")
            else -> "unsupported content of $name".toByteArray()
        }
    }

    fun epub(
        title: String,
        authors: List<String>,
        cover: ByteArray? = null,
    ): ByteArray {
        val creators = authors.joinToString("") { "<dc:creator>${xml(it)}</dc:creator>" }
        val coverMeta = if (cover != null) """<meta name="cover" content="cover-img"/>""" else ""
        val coverItem =
            if (cover != null) {
                """<item id="cover-img" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>"""
            } else {
                ""
            }
        val opf =
            """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="uid">urn:uuid:${title.hashCode()}</dc:identifier>
<dc:title>${xml(title)}</dc:title>$creators<dc:language>en</dc:language>$coverMeta
</metadata>
<manifest><item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>$coverItem</manifest>
<spine><itemref idref="ch1"/></spine>
</package>"""
        val container =
            """<?xml version="1.0"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>"""
        val chapter =
            """<?xml version="1.0"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>c</title></head>
<body><p>Hello ${xml(title)}</p></body></html>"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.entry("mimetype", "application/epub+zip".toByteArray())
            zip.entry("META-INF/container.xml", container.toByteArray())
            zip.entry("OEBPS/content.opf", opf.toByteArray())
            zip.entry("OEBPS/ch1.xhtml", chapter.toByteArray())
            if (cover != null) zip.entry("OEBPS/cover.jpg", cover)
        }
        return out.toByteArray()
    }

    fun jpeg(
        width: Int = 20,
        height: Int = 30,
    ): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "jpg", out)
        return out.toByteArray()
    }

    /** A small PDF. [text] null means pages with only a drawn rectangle (like a scan). */
    fun pdf(
        title: String? = null,
        author: String? = null,
        text: String? = null,
        pages: Int = 1,
    ): ByteArray {
        val sb = StringBuilder("%PDF-1.4\n")
        sb.append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        val kids = (0 until pages).joinToString(" ") { "${3 + it} 0 R" }
        sb.append("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count $pages >>\nendobj\n")
        repeat(pages) { i ->
            sb.append("${3 + i} 0 obj\n<< /Type /Page /Parent 2 0 R /Contents ${3 + pages + i} 0 R >>\nendobj\n")
        }
        repeat(pages) { i ->
            val body = if (text != null) "BT /F1 12 Tf 10 100 Td (${pdfEscape(text)} $i) Tj ET" else "0 0 100 100 re f"
            sb.append("${3 + pages + i} 0 obj\n<< /Length ${body.length} >>\nstream\n$body\nendstream\nendobj\n")
        }
        val info =
            listOfNotNull(title?.let { "/Title (${pdfEscape(it)})" }, author?.let { "/Author (${pdfEscape(it)})" })
        val infoId = 3 + 2 * pages
        sb.append("$infoId 0 obj\n<< ${info.joinToString(" ")} >>\nendobj\n")
        sb.append("trailer\n<< /Root 1 0 R /Info $infoId 0 R >>\n%%EOF\n")
        return sb.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun ZipOutputStream.entry(
        name: String,
        bytes: ByteArray,
    ) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun xml(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun pdfEscape(text: String) = text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
}
