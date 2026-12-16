package app.leggio.core.regression

import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.port.BookRepository
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.service.SkipReason
import app.leggio.core.support.FakeBookRepository
import app.leggio.core.support.TestFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Review finding: a duplicate that appears between findBySha256 and insert must be Skipped(DUPLICATE) with no orphan files. */
class DuplicateRaceRegressionTest {
    class ConstraintViolationException(
        message: String,
    ) : RuntimeException(message)

    /** findBySha256 misses once, then the row "appeared meanwhile": insert hits the unique constraint. */
    private class RacyRepository(
        private val inner: FakeBookRepository,
    ) : BookRepository by inner {
        private var firstLookup = true

        override fun findBySha256(sha256: String): Book? {
            if (firstLookup) {
                firstLookup = false
                return null
            }
            return inner.findBySha256(sha256)
        }

        override fun insert(book: Book): Unit = throw ConstraintViolationException("UNIQUE constraint failed: book.sha256")
    }

    @Test
    fun `duplicate appearing between lookup and insert is skipped and leaves no files`() {
        val bytes = TestFiles.epub("Raced", listOf("Someone"), cover = TestFiles.jpeg())
        val inner = FakeBookRepository()
        inner.insert(
            Book(
                id = "existing",
                sha256 = TestFiles.sha256(bytes),
                format = BookFormat.EPUB,
                title = "Raced",
                author = "Someone",
                coverPath = null,
                filePath = "books/existing.epub",
                sizeBytes = bytes.size.toLong(),
                hasText = null,
                source = BookSource.IMPORT,
                addedByProfileId = OWNER_PROFILE_ID,
                addedAt = 0L,
            ),
        )
        val rig = Rig(books = RacyRepository(inner))
        rig.assertSkipped(rig.import("raced.epub", bytes), SkipReason.DUPLICATE)
        assertEquals(1, inner.list().size)
    }
}
