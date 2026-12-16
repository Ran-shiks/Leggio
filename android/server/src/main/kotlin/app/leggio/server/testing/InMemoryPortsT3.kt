package app.leggio.server.testing

import app.leggio.core.model.ApprovalRequest
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.ServerSettings
import app.leggio.core.model.Session
import app.leggio.core.port.AccessRandom
import app.leggio.core.port.ApprovalNotifier
import app.leggio.core.port.ApprovalRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.DeviceAccessRepository
import app.leggio.core.port.DeviceRepository
import app.leggio.core.port.SecretHasher
import app.leggio.core.port.ServerSettingsRepository
import app.leggio.core.port.SessionRepository
import java.security.MessageDigest

/**
 * Clock tests move by hand. Starts at a fixed instant (2026-12-15 10:00 UTC).
 * With [real] it follows the system clock instead (the demo server, which nobody moves by hand).
 */
class FakeClock(
    var time: Long = 1_797_328_800_000L,
    private val real: Boolean = false,
) : Clock {
    /** Real mode (demo server): the real clock plus what [advanceMillis] moved it (T5 `/__demo/idle/advance`). */
    @Volatile
    private var skew = 0L

    override fun now(): Long = if (real) System.currentTimeMillis() + skew else time

    fun advanceMillis(millis: Long) {
        if (real) skew += millis else time += millis
    }

    fun advanceMinutes(minutes: Long) = advanceMillis(minutes * 60_000L)
}

/** One table for the T1 [DeviceRepository] and the T3 [DeviceAccessRepository] views. */
class InMemoryDeviceAccessRepository :
    DeviceAccessRepository,
    DeviceRepository {
    private val rows = linkedMapOf<String, Device>()

    override fun get(id: String): Device? = rows[id]

    override fun list(): List<Device> = rows.values.toList()

    override fun insert(device: Device) {
        check(device.id !in rows) { "duplicate device ${device.id}" }
        rows[device.id] = device
    }

    override fun updateStatus(
        id: String,
        status: DeviceStatus,
        approvedAt: Long?,
    ) {
        rows[id] = rows.getValue(id).copy(status = status, approvedAt = approvedAt ?: rows.getValue(id).approvedAt)
    }

    override fun updateLastSeen(
        id: String,
        at: Long,
    ) {
        rows[id] = rows.getValue(id).copy(lastSeenAt = at)
    }

    /** Backup restore: every row replaced at once. */
    fun replaceAll(devices: List<Device>) {
        rows.clear()
        devices.forEach { rows[it.id] = it }
    }

    /** Demo reset: forgets every browser, keeps the phone itself. */
    fun removeAllExcept(keepId: String) {
        rows.keys.removeAll { it != keepId }
    }

    /** T4 storage helpers used by [InMemoryGuestStore]. */
    fun moveToProfile(
        id: String,
        profileId: String,
    ) {
        rows[id] = rows.getValue(id).copy(profileId = profileId)
    }

    fun deleteOfProfile(profileId: String) {
        rows.values.removeAll { it.profileId == profileId }
    }
}

class InMemoryApprovalRepository : ApprovalRepository {
    private val rows = linkedMapOf<String, ApprovalRequest>()

    override fun get(id: String): ApprovalRequest? = rows[id]

    override fun pending(): List<ApprovalRequest> = rows.values.toList()

    override fun put(request: ApprovalRequest) {
        rows[request.id] = request
    }

    override fun remove(id: String) {
        rows.remove(id)
    }

    override fun clear() = rows.clear()
}

class InMemorySessionRepository : SessionRepository {
    private val rows = linkedMapOf<String, Session>()

    override fun get(token: String): Session? = rows[token]

    override fun list(): List<Session> = rows.values.toList()

    override fun put(session: Session) {
        rows[session.token] = session
    }

    override fun remove(token: String) {
        rows.remove(token)
    }

    override fun removeForDevice(deviceId: String) {
        rows.values.removeAll { it.deviceId == deviceId }
    }

    override fun clear() = rows.clear()
}

class InMemoryServerSettingsRepository(
    var settings: ServerSettings = ServerSettings(),
) : ServerSettingsRepository {
    override fun get(): ServerSettings = settings

    override fun put(settings: ServerSettings) {
        this.settings = settings
    }
}

/**
 * Codes come from [codes] in order (then random-looking ones); secrets and tokens count up so tests can predict them.
 * `FakeAccessRandom("481902")` makes the next server start use the code 481902.
 */
class FakeAccessRandom(
    vararg codes: String,
) : AccessRandom {
    private val queue = ArrayDeque(codes.toList())
    private var counter = 0

    /** Adds codes for the next starts, e.g. a second start gets "135790". */
    fun queueCode(code: String) = queue.addLast(code)

    override fun newCode(): String = queue.removeFirstOrNull() ?: "%06d".format(100_000 + (++counter * 7919) % 899_999)

    override fun newSecret(): String = "%064x".format(++counter + 1_000_000L)

    override fun newToken(): String = "%064x".format(++counter + 2_000_000L)
}

class Sha256Hasher : SecretHasher {
    override fun sha256Hex(secret: String): String =
        MessageDigest.getInstance("SHA-256").digest(secret.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

/** Records what the phone would show. `arrived` keeps every request in order; `closed` the ids that went away. */
class FakeApprovalNotifier : ApprovalNotifier {
    val arrived = mutableListOf<ApprovalRequest>()
    val closed = mutableListOf<String>()

    /** Requests the phone shows right now. */
    val shown: List<ApprovalRequest> get() = arrived.filter { it.id !in closed }

    override fun requestArrived(request: ApprovalRequest) {
        arrived += request
    }

    override fun requestClosed(requestId: String) {
        closed += requestId
    }
}
