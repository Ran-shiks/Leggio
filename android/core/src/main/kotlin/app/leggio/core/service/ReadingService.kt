package app.leggio.core.service

import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.ReadingStateRepository

class ReadingService(
    private val states: ReadingStateRepository,
    private val books: BookRepository,
    private val clock: Clock,
    private val currentProfileId: String = OWNER_PROFILE_ID,
    private val currentDeviceId: String = LOCAL_DEVICE_ID,
) {
    /** Opening a "to read" book makes it "reading"; a finished book stays finished. */
    fun open(bookId: String): ReadingState {
        val now = clock.now()
        val current = state(bookId)
        val status = if (current == null || current.status == ReadingStatus.TO_READ) ReadingStatus.READING else current.status
        return save((current ?: blank(bookId, now)).copy(status = status, lastOpenedAt = now), now)
    }

    /** Saves a position. From 99% onwards the status becomes "finished". */
    fun savePosition(
        bookId: String,
        locatorJson: String,
        progression: Double,
    ): ReadingState {
        val now = clock.now()
        val current = state(bookId) ?: blank(bookId, now)
        val status =
            when {
                progression >= FINISHED_FROM -> ReadingStatus.FINISHED
                current.status == ReadingStatus.TO_READ -> ReadingStatus.READING
                else -> current.status
            }
        return save(current.copy(locatorJson = locatorJson, progression = progression, status = status, lastOpenedAt = now), now)
    }

    /** Changes the status only; the position is untouched. */
    fun setStatus(
        bookId: String,
        status: ReadingStatus,
    ): ReadingState {
        val now = clock.now()
        return save((state(bookId) ?: blank(bookId, now)).copy(status = status), now)
    }

    fun state(bookId: String): ReadingState? = states.get(currentProfileId, bookId)

    private fun blank(
        bookId: String,
        now: Long,
    ) = ReadingState(currentProfileId, bookId, null, 0.0, ReadingStatus.TO_READ, null, now, currentDeviceId)

    private fun save(
        state: ReadingState,
        now: Long,
    ): ReadingState {
        val saved = state.copy(updatedAt = now, updatedByDeviceId = currentDeviceId)
        states.upsert(saved)
        return saved
    }

    private companion object {
        const val FINISHED_FROM = 0.99
    }
}
