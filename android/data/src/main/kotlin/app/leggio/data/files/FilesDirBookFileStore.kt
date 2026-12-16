package app.leggio.data.files

import app.leggio.core.port.BookFileStore
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream

class FilesDirBookFileStore(
    private val filesDir: File,
) : BookFileStore {
    override fun saveBook(
        bookId: String,
        extension: String,
        content: InputStream,
    ): String = write(File(filesDir, "books/$bookId.$extension")) { out -> content.use { it.copyTo(out) } }

    override fun saveCover(
        bookId: String,
        jpeg: ByteArray,
    ): String = write(File(filesDir, "covers/$bookId.jpg")) { it.write(jpeg) }

    override fun open(path: String): InputStream = contained(path)?.inputStream() ?: throw FileNotFoundException(path)

    override fun exists(path: String): Boolean = contained(path)?.exists() == true

    override fun delete(path: String) {
        contained(path)?.delete()
    }

    /** The file only if its canonical path lies under `books/` or `covers/` of the base dir; otherwise null. */
    private fun contained(path: String): File? {
        val file = File(path).let { if (it.isAbsolute) it else File(filesDir, path) }
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return null
        val base = filesDir.canonicalFile
        val ok =
            listOf("books", "covers").any { dir ->
                canonical.path.startsWith(File(base, dir).path + File.separator)
            }
        return if (ok) canonical else null
    }

    private fun write(
        target: File,
        body: (java.io.OutputStream) -> Unit,
    ): String {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        try {
            tmp.outputStream().use(body)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        return target.path
    }
}
