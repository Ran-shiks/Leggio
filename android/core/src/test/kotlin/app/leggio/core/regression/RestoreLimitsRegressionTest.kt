package app.leggio.core.regression

import app.leggio.core.model.Outcome
import app.leggio.core.port.BackupStore
import app.leggio.core.port.RestoreSession
import app.leggio.core.service.BackupService
import app.leggio.core.support.FakeClock
import app.leggio.core.support.FakeProfileRepository
import app.leggio.core.support.FakeServerSettings
import app.leggio.core.support.FakeSettingRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Review finding: restore must refuse zip bombs and traversal names, and never commit a refused backup. */
class RestoreLimitsRegressionTest {
    private class RecordingStore : BackupStore {
        val files = mutableListOf<String>()
        var committed = false
        var aborted = false

        override fun exportDatabase(): String = "{}"

        override fun listFiles(): List<String> = emptyList()

        override fun openFile(relativePath: String): InputStream = throw UnsupportedOperationException()

        override fun beginRestore(): RestoreSession =
            object : RestoreSession {
                override fun putFile(
                    relativePath: String,
                    content: InputStream,
                ) {
                    files += relativePath
                    content.readBytes()
                }

                override fun commit(databaseJson: String) {
                    committed = true
                }

                override fun abort() {
                    aborted = true
                }
            }
    }

    private val manifest = """{"formatVersion":1,"appVersion":"1.0","createdAt":1}"""

    private fun restore(build: (ZipOutputStream) -> Unit): Pair<Outcome<*>, RecordingStore> {
        val store = RecordingStore()
        val service = BackupService(store, FakeSettingRepository(), FakeServerSettings(), FakeProfileRepository(), { "1.0" }, FakeClock())
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use(build)
        return service.restore(ByteArrayInputStream(out.toByteArray())) to store
    }

    private fun ZipOutputStream.entry(
        name: String,
        bytes: ByteArray,
    ) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun assertRefused(result: Pair<Outcome<*>, RecordingStore>) {
        val (outcome, store) = result
        assertTrue(outcome is Outcome.Failed, "expected a refusal but got $outcome")
        assertEquals("backup.not_leggio", (outcome as Outcome.Failed).message.key)
        assertFalse(store.committed, "a refused backup must not be committed")
    }

    @Test
    fun `a valid backup is restored`() {
        val (outcome, store) =
            restore {
                it.entry("manifest.json", manifest.toByteArray())
                it.entry("database.json", """{"tables":{}}""".toByteArray())
                it.entry("books/a.epub", byteArrayOf(1))
            }
        assertTrue(outcome is Outcome.Ok, "$outcome")
        assertTrue(store.committed)
        assertEquals(listOf("books/a.epub"), store.files)
    }

    @Test
    fun `entry names that escape the data folder are refused`() {
        for (bad in listOf("books/../x.epub", "../x", "/etc/passwd", "books/a/b.epub", "books\\x.epub", "covers/..", "other/x")) {
            val result =
                restore {
                    it.entry("manifest.json", manifest.toByteArray())
                    it.entry("database.json", """{"tables":{}}""".toByteArray())
                    it.entry(bad, byteArrayOf(1))
                }
            assertRefused(result)
            assertTrue(result.second.aborted, "staging must be aborted for $bad")
        }
    }

    @Test
    fun `an oversize manifest is refused`() {
        assertRefused(restore { it.entry("manifest.json", ByteArray(65 * 1024) { ' '.code.toByte() }) })
    }

    @Test
    fun `more than 200000 entries are refused`() {
        val result =
            restore {
                it.entry("manifest.json", manifest.toByteArray())
                it.entry("database.json", """{"tables":{}}""".toByteArray())
                for (i in 0..200_000) {
                    it.putNextEntry(ZipEntry("books/d$i/"))
                    it.closeEntry()
                }
            }
        assertRefused(result)
    }

    @Test
    fun `a database json over 256 MB is refused`() {
        val chunk = ByteArray(1024 * 1024) { ' '.code.toByte() }
        val result =
            restore {
                it.entry("manifest.json", manifest.toByteArray())
                it.putNextEntry(ZipEntry("database.json"))
                repeat(257) { _ -> it.write(chunk) }
                it.closeEntry()
            }
        assertRefused(result)
    }
}
