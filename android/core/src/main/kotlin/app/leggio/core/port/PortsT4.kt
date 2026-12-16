package app.leggio.core.port

import app.leggio.core.model.Annotation
import app.leggio.core.model.Device
import app.leggio.core.model.Profile

/*
 * New in T4. Separate interfaces beside the T1/T3 ones so locked fakes stay valid. The server fake
 * (`InMemoryGuestStore`) and the Room store implement several of them on the same tables.
 */

/** Edits of `profile` rows (the T1 [ProfileRepository] only reads and inserts). */
interface GuestProfileRepository {
    fun update(profile: Profile)

    /** Removes the profile row only; `GuestService.delete` removes everything else through the other ports. */
    fun delete(profileId: String)
}

/** `guest_shelf_access`: the shelves each guest sees. No row = sees nothing. */
interface GuestShelfAccessRepository {
    fun shelfIds(profileId: String): List<String>

    /** Replaces the set. */
    fun setShelves(
        profileId: String,
        shelfIds: List<String>,
    )

    /** Guests that see the shelf (to notify them when it changes or is deleted). */
    fun profileIdsWithShelf(shelfId: String): List<String>

    fun removeProfile(profileId: String)

    fun removeShelf(shelfId: String)
}

/** `owner_overlay`: for each book, the guests whose notes the admin shows. */
interface OwnerOverlayRepository {
    fun guestIds(bookId: String): List<String>

    /** Replaces the set. */
    fun setGuests(
        bookId: String,
        guestProfileIds: List<String>,
    )

    fun removeProfile(profileId: String)

    fun removeBook(bookId: String)
}

/** Devices seen from the profile side: who owns them, moving them between profiles, removing them. */
interface DeviceProfileRepository {
    fun devicesOf(profileId: String): List<Device>

    /** Changes `device.profile_id` (demote to a new guest, promote to "owner"). */
    fun moveToProfile(
        deviceId: String,
        profileId: String,
    )

    fun deleteOfProfile(profileId: String)
}

/** What a profile owns beyond its devices: positions, annotations, colour names. */
interface ProfileDataRepository {
    /** Annotations of the profile that are not deleted (for the impact count). */
    fun annotationsOf(profileId: String): List<Annotation>

    /** Physically removes reading states, annotations (also logically deleted ones) and colour names of the profile. */
    fun deleteAllOf(profileId: String)
}

/** Convenience: every T4 port implemented by one store (Room in the app, in-memory in the server tests). */
interface GuestStore :
    GuestProfileRepository,
    GuestShelfAccessRepository,
    OwnerOverlayRepository,
    DeviceProfileRepository,
    ProfileDataRepository
