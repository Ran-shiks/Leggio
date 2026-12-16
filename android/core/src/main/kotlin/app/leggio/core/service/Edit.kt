package app.leggio.core.service

import app.leggio.core.model.Book
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.port.BookFileStore
import app.leggio.core.port.BookRepository

class BookEditor(
    private val books: BookRepository,
    private val files: BookFileStore,
) {
    fun changeDetails(
        bookId: String,
        title: String,
        author: String,
    ): Outcome<Book> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return Outcome.Failed(Message("book.title.empty"))
        val book = checkNotNull(books.get(bookId)) { "no book $bookId" }
        val changed = book.copy(title = cleanTitle, author = author.trim())
        books.update(changed)
        return Outcome.Ok(changed)
    }

    fun replaceCover(
        bookId: String,
        jpeg: ByteArray,
    ): Book {
        val book = checkNotNull(books.get(bookId)) { "no book $bookId" }
        val path = files.saveCover(bookId, jpeg)
        val changed = book.copy(coverPath = path)
        books.update(changed)
        return changed
    }
}

class BookDeleter(
    private val books: BookRepository,
    private val files: BookFileStore,
) {
    /** Removes the book, its file and cover, shelf links and reading states of every profile. */
    fun delete(bookId: String) {
        val book = books.get(bookId) ?: return
        books.delete(bookId)
        runCatching { files.delete(book.filePath) }
        book.coverPath?.let { runCatching { files.delete(it) } }
    }
}
