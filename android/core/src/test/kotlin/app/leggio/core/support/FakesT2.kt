package app.leggio.core.support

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
}

class FakeDeviceSettingsRepository : DeviceSettingsRepository {
    private val rows = linkedMapOf<String, String>()

    override fun get(deviceId: String): String? = rows[deviceId]

    override fun put(
        deviceId: String,
        settingsJson: String,
    ) {
        rows[deviceId] = settingsJson
    }
}
