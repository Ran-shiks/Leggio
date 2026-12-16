package app.leggio.data

import app.leggio.data.files.FilesDirBookFileStore
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.InputStream

class FileStoreTest {
    private lateinit var root: File
    private lateinit var store: FilesDirBookFileStore

    @Before
    fun setUp() {
        root = File(context.cacheDir, "store-test-${System.nanoTime()}").also { it.mkdirs() }
        store = FilesDirBookFileStore(root)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private class FailingStream(
        private val good: Int,
    ) : InputStream() {
        private var n = 0

        override fun read(): Int {
            if (n++ >= good) throw IOException("boom")
            return 7
        }
    }

    @Test
    fun saveBookCopiesBytesToBooksIdExt() {
        val bytes = ByteArray(300_000) { (it % 251).toByte() }
        val path = store.saveBook("id1", "epub", bytes.inputStream())
        assertEquals(File(root, "books/id1.epub").path, path)
        assertTrue(store.exists(path))
        assertArrayEquals(bytes, store.open(path).use { it.readBytes() })
        assertEquals(listOf("id1.epub"), File(root, "books").list()!!.toList())
    }

    @Test
    fun saveCoverWritesCoversIdJpg() {
        val jpeg = byteArrayOf(1, 2, 3, 4)
        val path = store.saveCover("id2", jpeg)
        assertEquals(File(root, "covers/id2.jpg").path, path)
        assertArrayEquals(jpeg, store.open(path).use { it.readBytes() })
    }

    @Test
    fun deleteRemovesFileAndExistsReflectsIt() {
        val path = store.saveBook("id3", "pdf", "x".byteInputStream())
        store.delete(path)
        assertFalse(store.exists(path))
        store.delete(path)
    }

    @Test
    fun failedSaveLeavesNoPartialFile() {
        assertThrows(IOException::class.java) { store.saveBook("bad", "pdf", FailingStream(1000)) }
        assertFalse(File(root, "books/bad.pdf").exists())
        assertEquals(emptyList<String>(), File(root, "books").list()!!.toList())
    }

    @Test
    fun failedOverwriteKeepsPreviousContent() {
        val path = store.saveBook("keep", "pdf", "old".byteInputStream())
        assertThrows(IOException::class.java) { store.saveBook("keep", "pdf", FailingStream(5)) }
        assertEquals("old", store.open(path).use { String(it.readBytes()) })
        assertEquals(listOf("keep.pdf"), File(root, "books").list()!!.toList())
    }
}
