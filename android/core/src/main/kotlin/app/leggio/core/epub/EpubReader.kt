package app.leggio.core.epub

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.net.URI
import java.util.zip.ZipFile
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

class EpubMetadata(
    val title: String?,
    val authors: List<String>,
    val cover: ByteArray?,
)

/** Reads title, authors and cover from the package (OPF) of an EPUB file. */
object EpubReader {
    private const val MAX_XML_BYTES = 5L * 1024 * 1024
    private const val MAX_COVER_BYTES = 20L * 1024 * 1024

    /** Returns null when the file is not a readable EPUB. */
    fun read(file: File): EpubMetadata? =
        try {
            ZipFile(file).use { zip -> readZip(zip) }
        } catch (e: java.io.IOException) {
            null
        } catch (e: org.xml.sax.SAXException) {
            null
        } catch (e: javax.xml.parsers.ParserConfigurationException) {
            null
        } catch (e: java.net.URISyntaxException) {
            null
        }

    private fun readZip(zip: ZipFile): EpubMetadata? {
        val container = parse(zip.bytes("META-INF/container.xml", MAX_XML_BYTES) ?: return null)
        val opfPath =
            elements(container, "rootfile")
                .map { it.getAttribute("full-path") }
                .firstOrNull { it.isNotBlank() } ?: return null
        val opf = parse(zip.bytes(opfPath, MAX_XML_BYTES) ?: return null)
        if (opf.documentElement?.localName != "package") return null
        return EpubMetadata(texts(opf, "title").firstOrNull(), texts(opf, "creator"), cover(zip, opf, opfPath))
    }

    private fun cover(
        zip: ZipFile,
        opf: Document,
        opfPath: String,
    ): ByteArray? {
        val items = elements(opf, "item")
        val coverId = elements(opf, "meta").firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
        val item =
            items.firstOrNull { it.getAttribute("properties").split(' ').contains("cover-image") }
                ?: items.firstOrNull { coverId != null && it.getAttribute("id") == coverId }
                ?: return null
        val href = item.getAttribute("href").substringBefore('#')
        if (href.isBlank()) return null
        val base = opfPath.substringBeforeLast('/', "")
        val resolved = URI(null, null, if (base.isEmpty()) href else "$base/$href", null).normalize().path.trimStart('/')
        return zip.bytes(resolved, MAX_COVER_BYTES)
    }

    private fun elements(
        doc: Document,
        name: String,
    ): List<Element> =
        doc.getElementsByTagNameNS("*", name).let { nodes ->
            (0 until nodes.length).map { nodes.item(it) as Element }
        }

    private fun texts(
        doc: Document,
        name: String,
    ): List<String> = elements(doc, name).map { it.textContent.trim() }.filter { it.isNotEmpty() }

    private fun ZipFile.bytes(
        name: String,
        limit: Long,
    ): ByteArray? {
        val entry = getEntry(name) ?: return null
        getInputStream(entry).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > limit) return null
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }
    }

    /**
     * Android's XML parser rejects some features the JVM one accepts, so each is set on its own and ignored if
     * unsupported. Files declaring entities are rejected and external resources are never fetched.
     */
    private fun parse(bytes: ByteArray): Document {
        if (decodeForGuard(bytes).contains("<!ENTITY")) throw org.xml.sax.SAXException("entities are not allowed")
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        attempt { factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        attempt { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        attempt { factory.isXIncludeAware = false }
        attempt { factory.isExpandEntityReferences = false }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
        return builder.parse(bytes.inputStream())
    }

    /** Decodes by BOM (UTF-8, UTF-16 BE/LE) so the entity guard sees the real characters; defaults to ISO-8859-1. */
    private fun decodeForGuard(bytes: ByteArray): String {
        fun b(i: Int) = bytes.getOrElse(i) { 0 }.toInt() and 0xFF
        return when {
            b(0) == 0xFE && b(1) == 0xFF -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            b(0) == 0xFF && b(1) == 0xFE -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            b(0) == 0xEF && b(1) == 0xBB && b(2) == 0xBF -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            // no BOM: "<?" in UTF-16 shows as 00 3C 00 3F or 3C 00 3F 00
            b(0) == 0x00 && b(1) == 0x3C -> String(bytes, Charsets.UTF_16BE)
            b(0) == 0x3C && b(1) == 0x00 -> String(bytes, Charsets.UTF_16LE)
            else -> String(bytes, Charsets.ISO_8859_1)
        }
    }

    private inline fun attempt(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            // this parser does not support the feature
        }
    }
}
