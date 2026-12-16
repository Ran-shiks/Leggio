package app.leggio.server.demo

import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.service.LOCAL_DEVICE_ID
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.server.routes.DemoBackend
import app.leggio.server.routes.DemoGuestDto
import app.leggio.server.routes.DemoGuestRequestDto
import app.leggio.server.routes.DemoTrustedDeviceDto
import app.leggio.server.testing.PhoneSide
import app.leggio.server.testing.Sha256Hasher
import app.leggio.server.testing.TestServer
import app.leggio.server.testing.TestServerOptions
import app.leggio.server.testing.seedGuest
import java.util.UUID

private val DEFAULT_COLOR_NAMES = listOf("Yellow", "Green", "Blue", "Pink", "Orange")

/** What the `/__demo` routes do to a demo server: the phone's side plus a way back to the freshly seeded state. */
class DemoControl(
    private val server: TestServer,
    private val options: TestServerOptions,
) : DemoBackend {
    override val phone: PhoneSide get() = server.phone

    override fun reset() {
        val deps = server.deps
        val repos = server.repos
        // A new start: sessions and requests are dropped, the code is the demo code again.
        server.random.queueCode(options.code)
        deps.access.startServer()
        repos.books.list().forEach { deps.deleter.delete(it.id) }
        deps.shelves.list().forEach { deps.shelves.delete(it.id) }
        repos.devices.removeAllExcept(LOCAL_DEVICE_ID)
        repos.guestStore.clear()
        repos.profiles.removeAllExcept(OWNER_PROFILE_ID)
        repos.states.removeAllExcept(OWNER_PROFILE_ID)
        repos.annotations.clear()
        repos.deviceSettings.clear()
        DEFAULT_COLOR_NAMES.forEachIndexed { index, name -> repos.colorLabels.put(OWNER_PROFILE_ID, index + 1, name) }
        repos.serverSettings.put(options.settings)
        DemoData.seed(server)
    }

    override fun trustedGuest(request: DemoGuestRequestDto): DemoGuestDto {
        val shelfIds =
            server.deps.shelves
                .list()
                .filter { it.name in request.shelfNames }
                .map { it.id }
        val guest =
            server.seedGuest(
                request.name,
                request.canDownload,
                request.canUpload,
                shelfIds,
                request.deviceLabel ?: "${request.name}'s browser",
            )
        return DemoGuestDto(guest.profile.id, guest.deviceId, guest.deviceSecret)
    }

    override fun trustedDevice(label: String): DemoTrustedDeviceDto {
        val id = "dev-" + UUID.randomUUID()
        val secret = server.random.newSecret()
        val now = server.clock.now()
        server.repos.devices.insert(
            Device(id, OWNER_PROFILE_ID, label, Sha256Hasher().sha256Hex(secret), DeviceStatus.APPROVED, null, now, now, null),
        )
        return DemoTrustedDeviceDto(id, secret)
    }
}
