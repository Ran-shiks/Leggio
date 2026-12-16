package app.leggio.core.service

import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Profile
import app.leggio.core.model.Role
import app.leggio.core.port.Clock
import app.leggio.core.port.ColorLabelRepository
import app.leggio.core.port.DeviceRepository
import app.leggio.core.port.ProfileRepository
import app.leggio.core.port.SettingRepository

class BootstrapService(
    private val profiles: ProfileRepository,
    private val devices: DeviceRepository,
    private val settings: SettingRepository,
    private val colorLabels: ColorLabelRepository,
    private val clock: Clock,
) {
    /** Idempotent: creates the owner profile, the local device, default settings and colour names. */
    fun start() {
        val now = clock.now()
        if (profiles.get(OWNER_PROFILE_ID) == null) {
            profiles.insert(Profile(OWNER_PROFILE_ID, "Io", Role.OWNER, canDownload = true, canUpload = true, createdAt = now))
        }
        if (devices.get(LOCAL_DEVICE_ID) == null) {
            devices.insert(
                Device(LOCAL_DEVICE_ID, OWNER_PROFILE_ID, "Phone", null, DeviceStatus.APPROVED, null, now, now, null),
            )
        }
        DEFAULT_SETTINGS.forEach { (key, value) -> if (settings.get(key) == null) settings.put(key, value) }
        DEFAULT_COLOR_NAMES.forEachIndexed { index, name ->
            if (colorLabels.get(OWNER_PROFILE_ID, index + 1) == null) colorLabels.put(OWNER_PROFILE_ID, index + 1, name)
        }
    }

    private companion object {
        val DEFAULT_SETTINGS =
            mapOf(
                "server.port" to "8080",
                "server.idle_timeout_min" to "30",
                "server.max_clients" to "5",
                "server.max_upload_mb" to "300",
                "backup.reminder_days" to "30",
            )
        val DEFAULT_COLOR_NAMES = listOf("Yellow", "Green", "Blue", "Pink", "Orange")
    }
}
