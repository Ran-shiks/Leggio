package app.leggio.server.testing

import app.leggio.core.model.Annotation
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.port.DeviceSettingsRepository

/** In-memory annotations. `upsert` replaces by id; deleted rows stay stored (logical deletion). */
class FakeAnnotationRepository : AnnotationRepository {
    private val rows = linkedMapOf<String, Annotation>()

    override fun get(id: String): Annotation? = rows[id]

    override fun list(
        bookId: String,
        profileId: String,
        includeDeleted: Boolean,
    ): List<Annotation> =
        rows.values.filter {
            it.bookId == bookId && it.profileId == profileId && (includeDeleted || it.deletedAt == null)
        }

    override fun listAllProfiles(bookId: String): List<Annotation> = rows.values.filter { it.bookId == bookId && it.deletedAt == null }

    override fun upsert(annotation: Annotation) {
        rows[annotation.id] = annotation
    }

    /** Demo reset. */
    fun clear() = rows.clear()

    /** Backup export / restore: every row, deleted ones included. */
    fun all(): List<Annotation> = rows.values.toList()

    fun replaceAll(annotations: List<Annotation>) {
        rows.clear()
        annotations.forEach { rows[it.id] = it }
    }

    fun removeProfile(profileId: String) {
        rows.values.removeAll { it.profileId == profileId }
    }

    fun ofProfile(profileId: String): List<Annotation> = rows.values.filter { it.profileId == profileId }
}

class FakeDeviceSettingsRepository : DeviceSettingsRepository {
    private val rows = linkedMapOf<String, String>()

    /** Demo reset. */
    fun clear() = rows.clear()

    override fun get(deviceId: String): String? = rows[deviceId]

    override fun put(
        deviceId: String,
        settingsJson: String,
    ) {
        rows[deviceId] = settingsJson
    }
}
