package app.leggio.server.testing

import app.leggio.core.model.Annotation
import app.leggio.core.model.Device
import app.leggio.core.model.Profile
import app.leggio.core.port.GuestStore

/**
 * In-memory implementation of every T4 port on top of the T1-T3 fakes (plain storage, no rules).
 * `TestRepositories.guestStore` is the instance the services use; tests may seed it directly.
 */
class InMemoryGuestStore(
    private val profiles: FakeProfileRepository,
    private val devices: InMemoryDeviceAccessRepository,
    private val states: FakeReadingStateRepository,
    private val annotations: FakeAnnotationRepository,
    private val colorLabels: FakeColorLabelRepository,
) : GuestStore {
    private val shelfRows = linkedMapOf<String, List<String>>()
    private val overlayRows = linkedMapOf<String, List<String>>()

    override fun update(profile: Profile) = profiles.replace(profile)

    override fun delete(profileId: String) = profiles.remove(profileId)

    override fun shelfIds(profileId: String): List<String> = shelfRows[profileId].orEmpty()

    override fun setShelves(
        profileId: String,
        shelfIds: List<String>,
    ) {
        shelfRows[profileId] = shelfIds.distinct()
    }

    override fun profileIdsWithShelf(shelfId: String): List<String> = shelfRows.filterValues { shelfId in it }.keys.toList()

    override fun removeShelf(shelfId: String) {
        shelfRows.keys.toList().forEach { shelfRows[it] = shelfRows.getValue(it) - shelfId }
    }

    override fun guestIds(bookId: String): List<String> = overlayRows[bookId].orEmpty()

    override fun setGuests(
        bookId: String,
        guestProfileIds: List<String>,
    ) {
        overlayRows[bookId] = guestProfileIds.distinct()
    }

    override fun removeBook(bookId: String) {
        overlayRows.remove(bookId)
    }

    /** Both [GuestShelfAccessRepository] and [OwnerOverlayRepository] have it: clears the profile from both tables. */
    override fun removeProfile(profileId: String) {
        shelfRows.remove(profileId)
        overlayRows.keys.toList().forEach { overlayRows[it] = overlayRows.getValue(it) - profileId }
    }

    override fun devicesOf(profileId: String): List<Device> = devices.list().filter { it.profileId == profileId }

    override fun moveToProfile(
        deviceId: String,
        profileId: String,
    ) = devices.moveToProfile(deviceId, profileId)

    override fun deleteOfProfile(profileId: String) = devices.deleteOfProfile(profileId)

    override fun annotationsOf(profileId: String): List<Annotation> = annotations.ofProfile(profileId).filter { it.deletedAt == null }

    override fun deleteAllOf(profileId: String) {
        states.removeProfile(profileId)
        annotations.removeProfile(profileId)
        colorLabels.removeProfile(profileId)
    }

    /** Backup export: (profileId, shelfId) and (bookId, guestProfileId) rows. */
    fun shelfAccessRows(): List<Pair<String, String>> = shelfRows.flatMap { (profile, shelves) -> shelves.map { profile to it } }

    fun overlayRows(): List<Pair<String, String>> = overlayRows.flatMap { (book, guests) -> guests.map { book to it } }

    /** Backup restore: both tables replaced at once. */
    fun replaceAll(
        shelfAccess: List<Pair<String, String>>,
        overlays: List<Pair<String, String>>,
    ) {
        shelfRows.clear()
        overlayRows.clear()
        shelfAccess.groupBy({ it.first }, { it.second }).forEach { (k, v) -> shelfRows[k] = v }
        overlays.groupBy({ it.first }, { it.second }).forEach { (k, v) -> overlayRows[k] = v }
    }

    /** Demo reset. */
    fun clear() {
        shelfRows.clear()
        overlayRows.clear()
    }
}
