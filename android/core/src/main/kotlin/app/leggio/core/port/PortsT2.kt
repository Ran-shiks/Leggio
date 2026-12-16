package app.leggio.core.port

import app.leggio.core.model.Annotation

/** Storage for annotations. Blocking calls. New in T2 (a separate interface so T1 fakes stay valid). */
interface AnnotationRepository {
    fun get(id: String): Annotation?

    /** Annotations of a book for one profile; deleted ones only when `includeDeleted`. */
    fun list(
        bookId: String,
        profileId: String,
        includeDeleted: Boolean = false,
    ): List<Annotation>

    /** Annotations of a book for every profile, not deleted (used for the deletion warning). */
    fun listAllProfiles(bookId: String): List<Annotation>

    fun upsert(annotation: Annotation)
}

/** Reader settings JSON per device (`device.settings_json`). New in T2. */
interface DeviceSettingsRepository {
    fun get(deviceId: String): String?

    fun put(
        deviceId: String,
        settingsJson: String,
    )
}
