package app.leggio.core.service

import app.leggio.core.epub.EpubReader
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.Message
import app.leggio.core.port.BookFileStore
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.IdGenerator
import app.leggio.core.port.PdfInspector
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** A file offered for import. `open` may be called more than once. */
class ImportCandidate(
    val name: String,
    val open: () -> InputStream,
)

enum class SkipReason { DUPLICATE, UNSUPPORTED_FORMAT, DAMAGED }

sealed interface ImportResult {
    val fileName: String

    data class Imported(
        override val fileName: String,
        val book: Book,
    ) : ImportResult

    /** `message` is the per-file message (for example "Already in your library: Dracula"). */
    data class Skipped(
        override val fileName: String,
        val reason: SkipReason,
        val message: Message,
    ) : ImportResult
}

data class ImportReport(
    val results: List<ImportResult>,
) {
    val imported: List<Book> get() = results.filterIsInstance<ImportResult.Imported>().map { it.book }
    val skipped: List<ImportResult.Skipped> get() = results.filterIsInstance<ImportResult.Skipped>()

    /** For example "1 book imported, 2 skipped". */
    fun summary(): Message {
        val plural = if (imported.size == 1) "one" else "other"
        val args = mapOf("imported" to imported.size.toString(), "skipped" to skipped.size.toString())
        val key = if (skipped.isEmpty()) "import.summary.clean.$plural" else "import.summary.$plural"
        return Message(key, args)
    }
}

class ImportService(
    private val books: BookRepository,
    private val files: BookFileStore,
    private val pdf: PdfInspector,
    private val clock: Clock,
    private val ids: IdGenerator,
    private val currentProfileId: String = OWNER_PROFILE_ID,
    private val coverQuality: CoverQuality? = null,
) {
    fun import(
        candidates: List<ImportCandidate>,
        source: BookSource = BookSource.IMPORT,
    ): ImportReport = ImportReport(candidates.map { importOne(it, source) })

    private fun skip(
        candidate: ImportCandidate,
        reason: SkipReason,
        message: Message,
    ) = ImportResult.Skipped(candidate.name, reason, message)

    private fun importOne(
        candidate: ImportCandidate,
        source: BookSource,
    ): ImportResult =
        try {
            importChecked(candidate, source)
        } catch (e: Exception) {
            skip(candidate, SkipReason.DAMAGED, Message("import.damaged", mapOf("file" to candidate.name)))
        }

    private fun importChecked(
        candidate: ImportCandidate,
        source: BookSource,
    ): ImportResult {
        val name = candidate.name
        val format =
            when (name.substringAfterLast('.', "").lowercase()) {
                "epub" -> BookFormat.EPUB
                "pdf" -> BookFormat.PDF
                else -> return skip(candidate, SkipReason.UNSUPPORTED_FORMAT, Message("import.unsupported", mapOf("file" to name)))
            }
        val damaged = skip(candidate, SkipReason.DAMAGED, Message("import.damaged", mapOf("file" to name)))
        val temp = File.createTempFile("leggio-import", ".tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val size =
                try {
                    candidate.open().use { input ->
                        temp.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                digest.update(buffer, 0, n)
                                out.write(buffer, 0, n)
                                total += n
                            }
                            total
                        }
                    }
                } catch (e: java.io.IOException) {
                    return damaged
                }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            val metadata = readMetadata(format, temp, name) ?: return damaged
            books.findBySha256(sha)?.let {
                return skip(candidate, SkipReason.DUPLICATE, Message("import.duplicate", mapOf("title" to it.title)))
            }
            val id = ids.newId()
            var path: String? = null
            var coverPath: String? = null
            val book: Book
            try {
                path = temp.inputStream().use { files.saveBook(id, format.name.lowercase(), it) }
                coverPath = metadata.cover?.let { files.saveCover(id, it) }
                book =
                    Book(
                        id = id,
                        sha256 = sha,
                        format = format,
                        title = metadata.title,
                        author = metadata.author,
                        coverPath = coverPath,
                        filePath = path,
                        sizeBytes = size,
                        hasText = metadata.hasText,
                        source = source,
                        addedByProfileId = currentProfileId,
                        addedAt = clock.now(),
                    )
                books.insert(book)
            } catch (t: Throwable) {
                path?.let { runCatching { files.delete(it) } }
                coverPath?.let { runCatching { files.delete(it) } }
                val existing = runCatching { books.findBySha256(sha) }.getOrNull()
                if (t is Exception && existing != null) {
                    return skip(candidate, SkipReason.DUPLICATE, Message("import.duplicate", mapOf("title" to existing.title)))
                }
                throw t
            }
            return ImportResult.Imported(name, book)
        } finally {
            temp.delete()
        }
    }

    private class Metadata(
        val title: String,
        val author: String,
        val cover: ByteArray?,
        val hasText: Boolean?,
    )

    private fun readMetadata(
        format: BookFormat,
        file: File,
        name: String,
    ): Metadata? {
        val fallback = name.substringBeforeLast('.')
        return when (format) {
            BookFormat.EPUB -> {
                val epub = EpubReader.read(file) ?: return null
                Metadata(epub.title ?: fallback, epub.authors.joinToString(", "), epub.cover, null)
            }
            BookFormat.PDF -> {
                val info = file.inputStream().use { pdf.inspect(it) } ?: return null
                val cover = file.inputStream().use { pdf.renderFirstPage(it) }?.takeUnless { coverQuality?.isBlank(it) == true }
                val title =
                    info.title
                        ?.trim()
                        .orEmpty()
                        .ifEmpty { fallback }
                Metadata(title, info.author?.trim().orEmpty(), cover, info.hasText)
            }
        }
    }
}
