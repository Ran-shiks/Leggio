package app.leggio.data.repo

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Profile
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Role
import app.leggio.core.model.Shelf
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.port.BookRepository
import app.leggio.core.port.ColorLabelRepository
import app.leggio.core.port.DeviceAccessRepository
import app.leggio.core.port.DeviceRepository
import app.leggio.core.port.DeviceSettingsRepository
import app.leggio.core.port.ProfileRepository
import app.leggio.core.port.ReadingStateRepository
import app.leggio.core.port.SettingRepository
import app.leggio.core.port.ShelfRepository
import app.leggio.data.db.AnnotationEntity
import app.leggio.data.db.BookEntity
import app.leggio.data.db.ColorLabelEntity
import app.leggio.data.db.DeviceEntity
import app.leggio.data.db.LeggioDatabase
import app.leggio.data.db.ProfileEntity
import app.leggio.data.db.ReadingStateEntity
import app.leggio.data.db.SettingEntity
import app.leggio.data.db.ShelfEntity

private fun Enum<*>.db(): String = name.lowercase()

private fun BookEntity.toModel() =
    Book(
        id,
        sha256,
        BookFormat.valueOf(format.uppercase()),
        title,
        author,
        coverPath,
        filePath,
        sizeBytes,
        hasText,
        BookSource.valueOf(source.uppercase()),
        addedByProfileId,
        addedAt,
    )

private fun Book.toEntity() =
    BookEntity(
        id,
        sha256,
        format.db(),
        title,
        author,
        coverPath,
        filePath,
        sizeBytes,
        hasText,
        source.db(),
        addedByProfileId,
        addedAt,
    )

class RoomBookRepository(
    private val db: LeggioDatabase,
) : BookRepository {
    private val dao = db.books()

    override fun get(id: String) = dao.get(id)?.toModel()

    override fun findBySha256(sha256: String) = dao.findBySha256(sha256)?.toModel()

    override fun list() = dao.list().map { it.toModel() }

    override fun insert(book: Book) = dao.insert(book.toEntity())

    override fun update(book: Book) = dao.update(book.toEntity())

    override fun delete(id: String) = dao.delete(id)
}

class RoomShelfRepository(
    db: LeggioDatabase,
) : ShelfRepository {
    private val dao = db.shelves()

    override fun list() = dao.list().map { Shelf(it.id, it.name, it.sortOrder, it.createdAt) }

    override fun insert(shelf: Shelf) = dao.insert(shelf.toEntity())

    override fun update(shelf: Shelf) = dao.update(shelf.toEntity())

    override fun delete(id: String) = dao.delete(id)

    override fun bookIds(shelfId: String) = dao.bookIds(shelfId)

    override fun shelfIds(bookId: String) = dao.shelfIds(bookId)

    override fun setBookShelves(
        bookId: String,
        shelfIds: List<String>,
    ) = dao.setBookShelves(bookId, shelfIds)

    private fun Shelf.toEntity() = ShelfEntity(id, name, sortOrder, createdAt)
}

class RoomReadingStateRepository(
    db: LeggioDatabase,
) : ReadingStateRepository {
    private val dao = db.readingStates()

    override fun get(
        profileId: String,
        bookId: String,
    ) = dao.get(profileId, bookId)?.toModel()

    override fun listForProfile(profileId: String) = dao.listForProfile(profileId).map { it.toModel() }

    override fun upsert(state: ReadingState) =
        dao.upsert(
            ReadingStateEntity(
                state.profileId,
                state.bookId,
                state.locatorJson,
                state.progression,
                state.status.db(),
                state.lastOpenedAt,
                state.updatedAt,
                state.updatedByDeviceId,
            ),
        )

    private fun ReadingStateEntity.toModel() =
        ReadingState(
            profileId,
            bookId,
            locatorJson,
            progression,
            ReadingStatus.valueOf(status.uppercase()),
            lastOpenedAt,
            updatedAt,
            updatedByDeviceId,
        )
}

class RoomProfileRepository(
    db: LeggioDatabase,
) : ProfileRepository {
    private val dao = db.profiles()

    override fun get(id: String) = dao.get(id)?.toModel()

    override fun list() = dao.list().map { it.toModel() }

    override fun insert(profile: Profile) =
        dao.insert(
            ProfileEntity(
                profile.id,
                profile.name,
                profile.role.db(),
                profile.canDownload,
                profile.canUpload,
                profile.createdAt,
            ),
        )

    private fun ProfileEntity.toModel() = Profile(id, name, Role.valueOf(role.uppercase()), canDownload, canUpload, createdAt)
}

class RoomDeviceRepository(
    db: LeggioDatabase,
) : DeviceRepository,
    DeviceAccessRepository {
    private val dao = db.devices()

    override fun updateStatus(
        id: String,
        status: DeviceStatus,
        approvedAt: Long?,
    ) = dao.updateStatus(id, status.db(), approvedAt)

    override fun updateLastSeen(
        id: String,
        at: Long,
    ) = dao.updateLastSeen(id, at)

    override fun get(id: String) = dao.get(id)?.toModel()

    override fun list() = dao.list().map { it.toModel() }

    override fun insert(device: Device) =
        dao.insert(
            DeviceEntity(
                device.id,
                device.profileId,
                device.label,
                device.secretHash,
                device.status.db(),
                device.settingsJson,
                device.createdAt,
                device.approvedAt,
                device.lastSeenAt,
            ),
        )

    private fun DeviceEntity.toModel() =
        Device(
            id,
            profileId,
            label,
            secretHash,
            DeviceStatus.valueOf(status.uppercase()),
            settingsJson,
            createdAt,
            approvedAt,
            lastSeenAt,
        )
}

class RoomSettingRepository(
    db: LeggioDatabase,
) : SettingRepository {
    private val dao = db.settings()

    override fun get(key: String) = dao.get(key)

    override fun put(
        key: String,
        value: String,
    ) = dao.put(SettingEntity(key, value))
}

class RoomColorLabelRepository(
    db: LeggioDatabase,
) : ColorLabelRepository {
    private val dao = db.colorLabels()

    override fun get(
        profileId: String,
        color: Int,
    ) = dao.get(profileId, color)

    override fun put(
        profileId: String,
        color: Int,
        name: String,
    ) = dao.put(ColorLabelEntity(profileId, color, name))
}

class RoomAnnotationRepository(
    db: LeggioDatabase,
) : AnnotationRepository {
    private val dao = db.annotations()

    override fun get(id: String) = dao.get(id)?.toModel()

    override fun list(
        bookId: String,
        profileId: String,
        includeDeleted: Boolean,
    ) = dao.list(bookId, profileId, includeDeleted).map { it.toModel() }

    override fun listAllProfiles(bookId: String) = dao.listAllProfiles(bookId).map { it.toModel() }

    override fun upsert(annotation: Annotation) =
        dao.upsert(
            AnnotationEntity(
                annotation.id,
                annotation.bookId,
                annotation.profileId,
                annotation.kind.db(),
                annotation.color,
                annotation.locatorJson,
                annotation.quote,
                annotation.note,
                annotation.createdAt,
                annotation.updatedAt,
                annotation.deletedAt,
                annotation.updatedByDeviceId,
            ),
        )

    private fun AnnotationEntity.toModel() =
        Annotation(
            id,
            bookId,
            profileId,
            AnnotationKind.valueOf(kind.uppercase()),
            color,
            locatorJson,
            quote,
            note,
            createdAt,
            updatedAt,
            deletedAt,
            updatedByDeviceId,
        )
}

class RoomDeviceSettingsRepository(
    db: LeggioDatabase,
) : DeviceSettingsRepository {
    private val dao = db.deviceSettings()

    override fun get(deviceId: String) = dao.get(deviceId)

    override fun put(
        deviceId: String,
        settingsJson: String,
    ) = dao.put(deviceId, settingsJson)
}
