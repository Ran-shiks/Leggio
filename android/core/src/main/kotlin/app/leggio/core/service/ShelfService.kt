package app.leggio.core.service

import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.model.Shelf
import app.leggio.core.port.Clock
import app.leggio.core.port.IdGenerator
import app.leggio.core.port.ShelfRepository

class ShelfService(
    private val shelves: ShelfRepository,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    fun create(name: String): Outcome<Shelf> {
        val clean = name.trim()
        taken(clean, null)?.let { return exists(it) }
        val shelf = Shelf(ids.newId(), clean, (shelves.list().maxOfOrNull { it.sortOrder } ?: -1) + 1, clock.now())
        shelves.insert(shelf)
        return Outcome.Ok(shelf)
    }

    fun rename(
        shelfId: String,
        newName: String,
    ): Outcome<Shelf> {
        val shelf = shelves.list().first { it.id == shelfId }
        val clean = newName.trim()
        taken(clean, shelfId)?.let { return exists(it) }
        val renamed = shelf.copy(name = clean)
        shelves.update(renamed)
        return Outcome.Ok(renamed)
    }

    fun delete(shelfId: String) {
        shelves.delete(shelfId)
        renumber(shelves.list())
    }

    fun move(
        shelfId: String,
        toPosition: Int,
    ) {
        val all = shelves.list().toMutableList()
        val shelf = all.firstOrNull { it.id == shelfId } ?: return
        all.remove(shelf)
        all.add(toPosition.coerceIn(0, all.size), shelf)
        renumber(all)
    }

    fun setBookShelves(
        bookId: String,
        shelfIds: List<String>,
    ) = shelves.setBookShelves(bookId, shelfIds.distinct())

    fun removeFromShelf(
        bookId: String,
        shelfId: String,
    ) = shelves.setBookShelves(bookId, shelves.shelfIds(bookId).filter { it != shelfId })

    fun list(): List<Shelf> = shelves.list()

    fun bookIds(shelfId: String): List<String> = shelves.bookIds(shelfId)

    private fun taken(
        name: String,
        exceptId: String?,
    ) = shelves.list().firstOrNull { it.id != exceptId && it.name.equals(name, ignoreCase = true) }

    /** The message names the shelf that already exists, as it is written there. */
    private fun exists(existing: Shelf) = Outcome.Failed(Message("shelf.exists", mapOf("name" to existing.name)))

    private fun renumber(ordered: List<Shelf>) {
        ordered.forEachIndexed { index, shelf -> if (shelf.sortOrder != index) shelves.update(shelf.copy(sortOrder = index)) }
    }
}
