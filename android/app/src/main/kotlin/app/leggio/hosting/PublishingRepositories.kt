package app.leggio.hosting

import app.leggio.core.model.Annotation
import app.leggio.core.model.Book
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.ReadingState
import app.leggio.core.model.Shelf
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.port.BookRepository
import app.leggio.core.port.DomainEventBus
import app.leggio.core.port.ReadingStateRepository
import app.leggio.core.port.ShelfRepository
import app.leggio.core.service.OWNER_PROFILE_ID

/*
 * Publishing decorators: what the phone changes is announced to the browsers (annotation.changed, annotation.deleted,
 * state.changed, library.changed). They wrap the repositories the phone's own services use, so the services in core
 * stay free of events. The server's services use the plain repositories and publish their own changes.
 */

class PublishingAnnotationRepository(
    private val inner: AnnotationRepository,
    private val bus: DomainEventBus,
) : AnnotationRepository by inner {
    override fun upsert(annotation: Annotation) {
        inner.upsert(annotation)
        bus.publish(
            if (annotation.deletedAt != null) {
                DomainEvent.AnnotationDeleted(annotation.id, annotation.bookId, annotation.profileId)
            } else {
                DomainEvent.AnnotationChanged(annotation)
            },
        )
    }
}

class PublishingReadingStateRepository(
    private val inner: ReadingStateRepository,
    private val bus: DomainEventBus,
    private val deviceLabel: String = "Phone",
) : ReadingStateRepository by inner {
    override fun upsert(state: ReadingState) {
        inner.upsert(state)
        bus.publish(
            DomainEvent.StateChanged(
                state.profileId,
                state.bookId,
                state.locatorJson,
                state.progression,
                state.updatedByDeviceId,
                deviceLabel,
            ),
        )
    }
}

class PublishingBookRepository(
    private val inner: BookRepository,
    private val bus: DomainEventBus,
) : BookRepository by inner {
    override fun insert(book: Book) {
        inner.insert(book)
        changed()
    }

    override fun update(book: Book) {
        inner.update(book)
        changed()
    }

    override fun delete(id: String) {
        inner.delete(id)
        changed()
    }

    private fun changed() = bus.publish(DomainEvent.LibraryChanged(OWNER_PROFILE_ID))
}

class PublishingShelfRepository(
    private val inner: ShelfRepository,
    private val bus: DomainEventBus,
) : ShelfRepository by inner {
    override fun insert(shelf: Shelf) {
        inner.insert(shelf)
        changed()
    }

    override fun update(shelf: Shelf) {
        inner.update(shelf)
        changed()
    }

    override fun delete(id: String) {
        inner.delete(id)
        changed()
    }

    override fun setBookShelves(
        bookId: String,
        shelfIds: List<String>,
    ) {
        inner.setBookShelves(bookId, shelfIds)
        changed()
    }

    private fun changed() = bus.publish(DomainEvent.LibraryChanged(OWNER_PROFILE_ID))
}
