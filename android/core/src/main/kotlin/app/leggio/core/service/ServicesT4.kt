package app.leggio.core.service

import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Book
import app.leggio.core.model.DeviceInfo
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.GuestInfo
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.model.OverlayAnnotation
import app.leggio.core.model.OverlayChoice
import app.leggio.core.model.Profile
import app.leggio.core.model.ProfileDeletionImpact
import app.leggio.core.model.Role
import app.leggio.core.model.Shelf
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.DeviceAccessRepository
import app.leggio.core.port.DeviceProfileRepository
import app.leggio.core.port.DomainEventBus
import app.leggio.core.port.GuestProfileRepository
import app.leggio.core.port.GuestShelfAccessRepository
import app.leggio.core.port.IdGenerator
import app.leggio.core.port.OwnerOverlayRepository
import app.leggio.core.port.ProfileDataRepository
import app.leggio.core.port.ProfileRepository
import app.leggio.core.port.SessionRepository
import app.leggio.core.port.ShelfRepository

/**
 * Which books and shelves a profile may see (US-4.02). The owner sees everything; a guest sees the books on the
 * shelves in `guest_shelf_access` and nothing else (a book on no shelf is invisible). The server asks this class
 * for every library, book, file, cover, state, annotation and event response: "not visible" = "not found".
 */
class BookVisibility(
    private val profiles: ProfileRepository,
    private val books: BookRepository,
    private val shelves: ShelfRepository,
    private val shelfAccess: GuestShelfAccessRepository,
) {
    fun canSee(
        profileId: String,
        bookId: String,
    ): Boolean {
        val profile = profiles.get(profileId) ?: return false
        if (books.get(bookId) == null) return false
        if (profile.role == Role.OWNER) return true
        val shared = shelfAccess.shelfIds(profileId).toSet()
        return shelves.shelfIds(bookId).any { it in shared }
    }

    fun visibleBooks(profileId: String): List<Book> {
        val profile = profiles.get(profileId) ?: return emptyList()
        if (profile.role == Role.OWNER) return books.list()
        val ids = visibleShelves(profileId).flatMap { shelves.bookIds(it.id) }.toSet()
        return books.list().filter { it.id in ids }
    }

    fun visibleShelves(profileId: String): List<Shelf> {
        val profile = profiles.get(profileId) ?: return emptyList()
        if (profile.role == Role.OWNER) return shelves.list()
        val shared = shelfAccess.shelfIds(profileId).toSet()
        return shelves.list().filter { it.id in shared }
    }

    /** Profiles that currently see the book (owner always): who receives its events. */
    fun profilesSeeing(bookId: String): Set<String> =
        profiles
            .list()
            .filter { canSee(it.id, bookId) }
            .map { it.id }
            .toSet()
}

/** US-4.01, 4.04, 4.07: guest profiles, their shelves and permissions, role changes, deletion. Phone and `/profiles` use it. */
class GuestService(
    private val profiles: ProfileRepository,
    private val guestProfiles: GuestProfileRepository,
    private val devices: DeviceAccessRepository,
    private val deviceProfiles: DeviceProfileRepository,
    private val shelfAccess: GuestShelfAccessRepository,
    private val overlays: OwnerOverlayRepository,
    private val profileData: ProfileDataRepository,
    private val sessions: SessionRepository,
    private val shelves: ShelfRepository,
    private val access: AccessService,
    private val bus: DomainEventBus,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    /**
     * Name for a new guest: the requested text trimmed, with " (2)", " (3)" ... added while another profile (owner
     * included, case-insensitive) already has it. Blank becomes "Guest".
     */
    fun uniqueName(requested: String): String = uniqueName(requested, null)

    private fun uniqueName(
        requested: String,
        exceptId: String?,
    ): String {
        val base = requested.trim().ifEmpty { DEFAULT_NAME }
        val taken =
            profiles
                .list()
                .filter { it.id != exceptId }
                .map { it.name.lowercase() }
                .toSet()
        if (base.lowercase() !in taken) return base
        var n = 2
        while ("$base ($n)".lowercase() in taken) n++
        return "$base ($n)"
    }

    /** Phone choice "Guest" (US-4.01): new profile named [uniqueName] of the request's label, no shelves, no permissions. */
    fun approveAsGuest(requestId: String): Outcome<Profile> {
        val request =
            access.pendingRequests().firstOrNull { it.id == requestId }
                ?: return Outcome.Failed(Message("error.not_found"))
        val profile = Profile(ids.newId(), uniqueName(request.label), Role.GUEST, false, false, clock.now())
        profiles.insert(profile)
        deviceProfiles.moveToProfile(request.deviceId, profile.id)
        return when (val approved = access.approveForProfile(requestId, profile.id)) {
            is Outcome.Ok -> Outcome.Ok(profile)
            is Outcome.Failed -> {
                deviceProfiles.moveToProfile(request.deviceId, OWNER_PROFILE_ID)
                guestProfiles.delete(profile.id)
                approved
            }
        }
    }

    /** The profile row (owner or guest), or null; the server reads role and permissions from it on every request. */
    fun profileOf(profileId: String): Profile? = profiles.get(profileId)

    /** Guests (not the owner), oldest first. */
    fun list(): List<GuestInfo> =
        profiles
            .list()
            .filter { it.role == Role.GUEST }
            .sortedBy { it.createdAt }
            .map { info(it) }

    fun get(profileId: String): GuestInfo? = guest(profileId)?.let { info(it) }

    private fun guest(profileId: String): Profile? = profiles.get(profileId)?.takeIf { it.role == Role.GUEST }

    private fun info(profile: Profile): GuestInfo {
        val connected = sessions.list().map { it.deviceId }.toSet()
        val own = deviceProfiles.devicesOf(profile.id)
        val shown =
            own
                .filter { it.status != DeviceStatus.PENDING }
                .sortedByDescending { it.createdAt }
                .map {
                    DeviceInfo(it.id, it.label, it.profileId, Role.GUEST, it.status, it.createdAt, it.lastSeenAt, it.id in connected)
                }
        return GuestInfo(
            profile = profile,
            devices = shown,
            shelfIds = shelfAccess.shelfIds(profile.id),
            lastAccessAt = own.mapNotNull { it.lastSeenAt }.maxOrNull(),
            impact = impactOf(profile.id, own.size),
        )
    }

    private fun impactOf(
        profileId: String,
        deviceCount: Int,
    ): ProfileDeletionImpact {
        val highlights = profileData.annotationsOf(profileId).filter { it.kind == AnnotationKind.HIGHLIGHT && it.deletedAt == null }
        return ProfileDeletionImpact(highlights.size, highlights.count { !it.note.isNullOrBlank() }, deviceCount)
    }

    /** Name (made unique) and permissions; null leaves a value as it is. Publishes `library.changed` for that guest. */
    fun update(
        profileId: String,
        name: String? = null,
        canDownload: Boolean? = null,
        canUpload: Boolean? = null,
    ): Outcome<Profile> {
        val current = guest(profileId) ?: return Outcome.Failed(Message("guest.not_found"))
        if (name != null && name.isBlank()) return Outcome.Failed(Message("guest.name_empty"))
        val updated =
            current.copy(
                name = name?.let { uniqueName(it, profileId) } ?: current.name,
                canDownload = canDownload ?: current.canDownload,
                canUpload = canUpload ?: current.canUpload,
            )
        guestProfiles.update(updated)
        bus.publish(DomainEvent.LibraryChanged(profileId))
        return Outcome.Ok(updated)
    }

    /** Replaces the shared shelves; publishes `library.changed` for that guest (US-4.02: disappears within 2 s). */
    fun setShelves(
        profileId: String,
        shelfIds: List<String>,
    ): Outcome<Unit> {
        guest(profileId) ?: return Outcome.Failed(Message("guest.not_found"))
        val known = shelves.list().map { it.id }.toSet()
        if (shelfIds.any { it !in known }) return Outcome.Failed(Message("error.bad_request"))
        shelfAccess.setShelves(profileId, shelfIds.distinct())
        bus.publish(DomainEvent.LibraryChanged(profileId))
        return Outcome.Ok(Unit)
    }

    fun impact(profileId: String): ProfileDeletionImpact? =
        guest(profileId)?.let { impactOf(profileId, deviceProfiles.devicesOf(profileId).size) }

    /**
     * Deletes profile, devices (sessions closed, `session.revoked` published), positions, annotations, colour names,
     * shelf access and overlay rows (US-4.07). The caller shows [impact] and asks for confirmation first.
     */
    fun delete(profileId: String): Outcome<Unit> {
        guest(profileId) ?: return Outcome.Failed(Message("guest.not_found"))
        val own = deviceProfiles.devicesOf(profileId)
        own.forEach { sessions.removeForDevice(it.id) }
        profileData.deleteAllOf(profileId)
        shelfAccess.removeProfile(profileId)
        overlays.removeProfile(profileId)
        deviceProfiles.deleteOfProfile(profileId)
        guestProfiles.delete(profileId)
        own.forEach { bus.publish(DomainEvent.SessionRevoked(it.id)) }
        return Outcome.Ok(Unit)
    }

    /**
     * `POST /devices/{id}/demote`: an owner device gets a new guest profile named [name] (made unique) and is signed
     * out; it enters as that guest next time. The owner's own data stays with the owner.
     */
    fun demoteDevice(
        deviceId: String,
        name: String,
    ): Outcome<Profile> {
        val device = devices.get(deviceId)
        if (device == null || deviceId == LOCAL_DEVICE_ID || device.profileId != OWNER_PROFILE_ID) {
            return Outcome.Failed(Message("guest.device_not_admin"))
        }
        if (name.isBlank()) return Outcome.Failed(Message("guest.name_empty"))
        val profile = Profile(ids.newId(), uniqueName(name), Role.GUEST, false, false, clock.now())
        profiles.insert(profile)
        deviceProfiles.moveToProfile(deviceId, profile.id)
        signOut(deviceId)
        return Outcome.Ok(profile)
    }

    /** Phone only, no HTTP route: moves a guest's device to profile "owner" and signs it out. */
    fun promoteDevice(deviceId: String): Outcome<Unit> {
        val device = devices.get(deviceId)
        if (device == null || deviceId == LOCAL_DEVICE_ID || guest(device.profileId) == null) {
            return Outcome.Failed(Message("guest.device_not_guest"))
        }
        deviceProfiles.moveToProfile(deviceId, OWNER_PROFILE_ID)
        signOut(deviceId)
        return Outcome.Ok(Unit)
    }

    /** Before a shelf is deleted: drops its `guest_shelf_access` rows and tells the guests who saw it. */
    fun forgetShelf(shelfId: String) {
        val affected = shelfAccess.profileIdsWithShelf(shelfId)
        shelfAccess.removeShelf(shelfId)
        affected.forEach { bus.publish(DomainEvent.LibraryChanged(it)) }
    }

    /** Before a book is deleted: drops its `owner_overlay` rows. */
    fun forgetBook(bookId: String) = overlays.removeBook(bookId)

    private fun signOut(deviceId: String) {
        sessions.removeForDevice(deviceId)
        bus.publish(DomainEvent.SessionRevoked(deviceId))
    }

    private companion object {
        const val DEFAULT_NAME = "Guest"
    }
}

/** US-4.06: "Show notes of ..." for the admin, book by book. */
class OverlayService(
    private val profiles: ProfileRepository,
    private val overlays: OwnerOverlayRepository,
    private val annotations: AnnotationRepository,
    private val visibility: BookVisibility,
) {
    private fun guests(): List<Profile> = profiles.list().filter { it.role == Role.GUEST }

    /** Guests who can see the book, each with the switch state. */
    fun choices(bookId: String): List<OverlayChoice> {
        val shown = overlays.guestIds(bookId).toSet()
        return guests().filter { visibility.canSee(it.id, bookId) }.map { OverlayChoice(it, it.id in shown) }
    }

    /** Replaces the guests shown on this book; ids that are not guests are refused. Other books are not touched. */
    fun setShown(
        bookId: String,
        guestProfileIds: List<String>,
    ): Outcome<Unit> {
        val valid = guests().map { it.id }.toSet()
        if (guestProfileIds.any { it !in valid }) return Outcome.Failed(Message("guest.not_a_guest"))
        overlays.setGuests(bookId, guestProfileIds.distinct())
        return Outcome.Ok(Unit)
    }

    /** Not-deleted annotations of the shown guests on the book, for the owner's `GET /books/{id}/annotations`. */
    fun shownAnnotations(bookId: String): List<OverlayAnnotation> {
        val shown = shownGuestIds(bookId)
        return guests()
            .filter { it.id in shown && visibility.canSee(it.id, bookId) }
            .flatMap { guest -> annotations.list(bookId, guest.id).map { OverlayAnnotation(it, guest.name) } }
    }

    /** Guest ids shown on the book: the owner's sessions receive those guests' annotation events. */
    fun shownGuestIds(bookId: String): Set<String> = overlays.guestIds(bookId).toSet()
}
