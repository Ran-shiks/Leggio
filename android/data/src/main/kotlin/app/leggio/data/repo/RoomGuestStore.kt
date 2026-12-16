package app.leggio.data.repo

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Profile
import app.leggio.core.port.GuestStore
import app.leggio.data.db.AnnotationEntity
import app.leggio.data.db.DeviceEntity
import app.leggio.data.db.LeggioDatabase

/**
 * Room implementation of the T4 ports on the existing tables `profile`, `guest_shelf_access`, `owner_overlay`,
 * `device`, `reading_state`, `annotation`, `color_label`. No schema change: deleting a profile also cascades.
 */
class RoomGuestStore(
    database: LeggioDatabase,
) : GuestStore {
    private val dao = database.guests()

    override fun update(profile: Profile) = dao.updateProfile(profile.id, profile.name, profile.canDownload, profile.canUpload)

    override fun delete(profileId: String) = dao.deleteProfile(profileId)

    override fun shelfIds(profileId: String): List<String> = dao.shelfIds(profileId)

    override fun setShelves(
        profileId: String,
        shelfIds: List<String>,
    ) = dao.setShelves(profileId, shelfIds)

    override fun profileIdsWithShelf(shelfId: String): List<String> = dao.profileIdsWithShelf(shelfId)

    override fun removeShelf(shelfId: String) = dao.removeShelf(shelfId)

    override fun guestIds(bookId: String): List<String> = dao.overlayGuestIds(bookId)

    override fun setGuests(
        bookId: String,
        guestProfileIds: List<String>,
    ) = dao.setOverlayGuests(bookId, guestProfileIds)

    override fun removeBook(bookId: String) = dao.removeBookOverlays(bookId)

    /** Clears the profile from `guest_shelf_access` and `owner_overlay`. */
    override fun removeProfile(profileId: String) {
        dao.clearShelves(profileId)
        dao.removeProfileOverlays(profileId)
    }

    override fun devicesOf(profileId: String): List<Device> = dao.devicesOf(profileId).map { it.toModel() }

    override fun moveToProfile(
        deviceId: String,
        profileId: String,
    ) = dao.moveDevice(deviceId, profileId)

    override fun deleteOfProfile(profileId: String) = dao.deleteDevicesOf(profileId)

    override fun annotationsOf(profileId: String): List<Annotation> = dao.annotationsOf(profileId).map { it.toModel() }

    override fun deleteAllOf(profileId: String) = dao.deleteDataOf(profileId)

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
