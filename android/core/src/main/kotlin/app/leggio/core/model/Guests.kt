package app.leggio.core.model

/** A guest as the management screens show it (phone "Guests" screen and the browser's guest page). */
data class GuestInfo(
    val profile: Profile,
    /** Approved or revoked devices of the guest, newest first. */
    val devices: List<DeviceInfo>,
    /** Shelves shared with the guest (`guest_shelf_access`). */
    val shelfIds: List<String>,
    /** Latest `last_seen_at` of the guest's devices, null if never. */
    val lastAccessAt: Long?,
    /** What deleting the guest would remove: shown in the confirmation. */
    val impact: ProfileDeletionImpact,
)

/** "8 highlights and 2 notes will be deleted" for a guest profile, plus how many devices go with it. */
data class ProfileDeletionImpact(
    val highlights: Int,
    val notes: Int,
    val devices: Int,
)

/** A guest's annotation shown to the admin through "Show notes of ...". Always read-only. */
data class OverlayAnnotation(
    val annotation: Annotation,
    val guestName: String,
)

/** A guest whose notes can be shown on a book, with the current switch position (`owner_overlay`). */
data class OverlayChoice(
    val guest: Profile,
    val shown: Boolean,
)
