package app.leggio.core.service

import app.leggio.core.model.LibraryEntry
import app.leggio.core.model.ReadingStatus
import app.leggio.core.port.BookRepository
import app.leggio.core.port.ReadingStateRepository
import app.leggio.core.port.ShelfRepository
import java.text.Normalizer

enum class SortOrder { LAST_READ, TITLE, AUTHOR, DATE_ADDED }

data class LibraryQuery(
    val search: String = "",
    val status: ReadingStatus? = null,
    val shelfId: String? = null,
    val sort: SortOrder = SortOrder.LAST_READ,
)

class LibraryService(
    private val books: BookRepository,
    private val shelves: ShelfRepository,
    private val states: ReadingStateRepository,
    private val currentProfileId: String = OWNER_PROFILE_ID,
) {
    /** Search ignores case and accents and looks at title and author. Dates sort newest first, never-read last. */
    fun query(
        query: LibraryQuery,
        profileId: String = currentProfileId,
    ): List<LibraryEntry> {
        val stateByBook = states.listForProfile(profileId).associateBy { it.bookId }
        val onShelf = query.shelfId?.let { shelves.bookIds(it).toSet() }
        val needle = fold(query.search.trim())
        val entries =
            books
                .list()
                .asSequence()
                .filter { onShelf == null || it.id in onShelf }
                .map { LibraryEntry(it, stateByBook[it.id]) }
                .filter { query.status == null || (it.state?.status ?: ReadingStatus.TO_READ) == query.status }
                .filter { needle.isEmpty() || needle in fold(it.book.title) || needle in fold(it.book.author) }
                .toList()
        val byTitle = compareBy<LibraryEntry>({ it.book.title.lowercase() }, { it.book.id })
        return when (query.sort) {
            SortOrder.TITLE -> entries.sortedWith(byTitle)
            SortOrder.AUTHOR -> entries.sortedWith(compareBy<LibraryEntry> { it.book.author.lowercase() }.then(byTitle))
            SortOrder.DATE_ADDED -> entries.sortedWith(compareByDescending<LibraryEntry> { it.book.addedAt }.then(byTitle))
            SortOrder.LAST_READ ->
                entries.sortedWith(
                    compareBy<LibraryEntry> { it.state?.lastOpenedAt == null }
                        .thenByDescending { it.state?.lastOpenedAt ?: 0L }
                        .then(byTitle),
                )
        }
    }

    private fun fold(text: String): String =
        Normalizer
            .normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()
}
