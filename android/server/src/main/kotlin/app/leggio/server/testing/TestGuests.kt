package app.leggio.server.testing

import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Profile
import app.leggio.core.model.Role
import app.leggio.core.service.OWNER_PROFILE_ID
import java.util.concurrent.atomic.AtomicInteger

/*
 * T4 test seams (the design notes "T4 additions"). Seeding writes straight to storage, the way a
 * browser approved "when the server ran before" would look; entering goes through the real `/auth/join`.
 */

private val seedCounter = AtomicInteger()

/** A guest profile with one approved device whose secret is known, so a client can enter with the code only. */
class SeededGuest(
    val profile: Profile,
    val deviceId: String,
    val deviceSecret: String,
)

/** An approved device of the admin profile with a known secret ("Office PC"). */
class SeededDevice(
    val deviceId: String,
    val deviceSecret: String,
    val label: String,
)

/**
 * Creates a guest straight in storage: profile, one approved device, and the shelves in [shelfIds] shared.
 * No event is published and no session is opened. Permissions are off unless given.
 */
fun TestServer.seedGuest(
    name: String,
    canDownload: Boolean = false,
    canUpload: Boolean = false,
    shelfIds: List<String> = emptyList(),
    deviceLabel: String = "$name's browser",
): SeededGuest {
    val n = seedCounter.incrementAndGet()
    val now = clock.now()
    val profile = Profile("guest-$n", name, Role.GUEST, canDownload, canUpload, now)
    repos.profiles.insert(profile)
    repos.guestStore.setShelves(profile.id, shelfIds)
    val device = seedDevice(profile.id, deviceLabel)
    return SeededGuest(profile, device.deviceId, device.deviceSecret)
}

/** An approved device of the admin profile ("the device 'Office PC' belongs to the admin"). */
fun TestServer.seedAdminDevice(label: String = "Office PC"): SeededDevice = seedDevice(OWNER_PROFILE_ID, label)

private fun TestServer.seedDevice(
    profileId: String,
    label: String,
): SeededDevice {
    val id = "dev-seed-${seedCounter.incrementAndGet()}"
    val secret = random.newSecret()
    val now = clock.now()
    repos.devices.insert(Device(id, profileId, label, Sha256Hasher().sha256Hex(secret), DeviceStatus.APPROVED, null, now, now, null))
    return SeededDevice(id, secret, label)
}

/** Enters with the code and the device's id and secret (what a returning browser does). Expects 200 and keeps the cookie. */
fun TestServer.enter(
    device: SeededDevice,
    remoteAddress: String = "192.168.1.${100 + seedCounter.incrementAndGet() % 100}",
): TestClient =
    client(remoteAddress).also {
        val answer =
            it.join(
                checkNotNull(accessCode) {
                    "start the server first"
                },
                device.label,
                device.label,
                device.deviceId,
                device.deviceSecret,
            )
        check(answer.status == 200) { "could not enter as ${device.label}: ${answer.status} ${answer.text}" }
    }

/** A client logged in as this guest (the server must be started). */
fun TestServer.clientFor(
    guest: SeededGuest,
    remoteAddress: String = "192.168.1.${100 + seedCounter.incrementAndGet() % 100}",
): TestClient = enter(SeededDevice(guest.deviceId, guest.deviceSecret, "${guest.profile.name}'s browser"), remoteAddress)

/** A client logged in as the admin, through a freshly seeded admin device. */
fun TestServer.adminClient(remoteAddress: String = "192.168.1.51"): TestClient = enter(seedAdminDevice("Admin browser"), remoteAddress)

/**
 * The whole story of US-4.01 in one call: a new browser named [name] sends the code, the phone answers "Guest",
 * the browser polls and is in. Returns the client (cookie set). `phone.approveAsGuest` is the phone's side.
 */
fun TestServer.joinAsGuest(
    name: String,
    remoteAddress: String = "192.168.1.${100 + seedCounter.incrementAndGet() % 100}",
): TestClient {
    val browser = client(remoteAddress)
    val waiting = browser.join(checkNotNull(accessCode) { "start the server first" }, name = name)
    check(waiting.status == 202) { "expected 202, got ${waiting.status}" }
    val request = approvals.shown.last()
    check(phone.approveAsGuest(request.id) is app.leggio.core.model.Outcome.Ok) { "the phone could not approve as guest" }
    return browser.also { it.get("/api/v1/auth/requests/${request.id}") }
}
