package app.leggio.core.regression

import org.junit.jupiter.api.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Review findings: zip bomb with understated entry size, and UTF-16 DOCTYPE entity declarations (billion laughs). */
class HostileXmlRegressionTest {
    private val rig = Rig()

    private val laughs = """<!DOCTYPE p [<!ENTITY a "aaaaaaaaaa"><!ENTITY b "&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;">]><p>&b;</p>"""

    private fun utf16(
        text: String,
        bigEndian: Boolean,
    ): ByteArray {
        val bom = if (bigEndian) byteArrayOf(0xFE.toByte(), 0xFF.toByte()) else byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        return bom + text.toByteArray(if (bigEndian) Charsets.UTF_16BE else Charsets.UTF_16LE)
    }

    @Test
    fun `utf16 big endian opf declaring entities is damaged`() {
        rig.assertDamagedAndEmpty(rig.import("a.epub", Zips.epub(utf16(laughs, true))))
    }

    @Test
    fun `utf16 little endian opf declaring entities is damaged`() {
        rig.assertDamagedAndEmpty(rig.import("a.epub", Zips.epub(utf16(laughs, false))))
    }

    @Test
    fun `utf16 container declaring entities is damaged`() {
        val bytes = Zips.zip("META-INF/container.xml" to utf16(laughs, false), "OEBPS/content.opf" to "<package/>".toByteArray())
        rig.assertDamagedAndEmpty(rig.import("a.epub", bytes))
    }

    @Test
    fun `opf of 300 MB with understated size is damaged quickly without exhausting the heap`() {
        val file = File.createTempFile("leggio-bomb", ".epub")
        try {
            writeBomb(file, 300L * 1024 * 1024)
            patchUncompressedSize(file, "OEBPS/content.opf", 100)
            // Run on a worker thread so an OutOfMemoryError fails this test instead of killing the whole test JVM.
            var failure: Throwable? = null
            var result: app.leggio.core.service.ImportResult? = null
            val worker =
                Thread {
                    try {
                        result = rig.importFile("bomb.epub", file)
                    } catch (t: Throwable) {
                        failure = t
                    }
                }
            worker.start()
            worker.join(10_000)
            if (worker.isAlive) {
                org.junit.jupiter.api.Assertions
                    .fail<Unit>("import still running after 10 s")
            }
            failure?.let {
                org.junit.jupiter.api.Assertions
                    .fail<Unit>("import threw $it")
            }
            rig.assertDamagedAndEmpty(result!!)
        } finally {
            file.delete()
        }
    }

    private fun writeBomb(
        file: File,
        opfBytes: Long,
    ) {
        ZipOutputStream(file.outputStream().buffered()).use { z ->
            z.putNextEntry(ZipEntry("META-INF/container.xml"))
            z.write(Zips.CONTAINER.toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("OEBPS/content.opf")) // no size given: data descriptor
            z.write("""<package xmlns="http://www.idpf.org/2007/opf"><metadata><!--""".toByteArray())
            val chunk = ByteArray(1024 * 1024) { 'A'.code.toByte() }
            var left = opfBytes
            while (left > 0) {
                val n = minOf(left, chunk.size.toLong()).toInt()
                z.write(chunk, 0, n)
                left -= n
            }
            z.write("--></metadata></package>".toByteArray())
            z.closeEntry()
        }
    }

    /** Rewrites the uncompressed size in the central directory so ZipFile reports a small, false size. */
    private fun patchUncompressedSize(
        file: File,
        entryName: String,
        fakeSize: Int,
    ) {
        RandomAccessFile(file, "rw").use { raf ->
            val tail = ByteArray(minOf(raf.length(), 1024L).toInt())
            raf.seek(raf.length() - tail.size)
            raf.readFully(tail)
            val eocd = (tail.size - 22 downTo 0).first { ByteBuffer.wrap(tail, it, 4).order(ByteOrder.LITTLE_ENDIAN).int == 0x06054b50 }
            val cdOffset =
                ByteBuffer
                    .wrap(tail, eocd + 16, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int
                    .toLong() and 0xFFFFFFFFL
            val entries =
                ByteBuffer
                    .wrap(tail, eocd + 10, 2)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .short
                    .toInt()
            var pos = cdOffset
            repeat(entries) {
                val header = ByteArray(46)
                raf.seek(pos)
                raf.readFully(header)
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val nameLen = bb.getShort(28).toInt()
                val extraLen = bb.getShort(30).toInt()
                val commentLen = bb.getShort(32).toInt()
                val name = ByteArray(nameLen).also { raf.readFully(it) }.toString(Charsets.UTF_8)
                if (name == entryName) {
                    raf.seek(pos + 24)
                    raf.write(
                        ByteBuffer
                            .allocate(4)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .putInt(fakeSize)
                            .array(),
                    )
                    return
                }
                pos += 46 + nameLen + extraLen + commentLen
            }
            error("entry $entryName not found")
        }
    }
}
