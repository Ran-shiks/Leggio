package app.leggio.core.port

import app.leggio.core.model.ApprovalRequest
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.NetworkAddress
import app.leggio.core.model.Outcome
import app.leggio.core.model.ServerSettings
import app.leggio.core.model.ServerStatus
import app.leggio.core.model.Session
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Device rows with the access fields. New in T3 (a separate interface so the T1 [DeviceRepository] and its fakes stay valid).
 * Only the SHA-256 of a device secret is ever stored (`Device.secretHash`, lowercase hex).
 */
interface DeviceAccessRepository {
    fun get(id: String): Device?

    fun list(): List<Device>

    fun insert(device: Device)

    fun updateStatus(
        id: String,
        status: DeviceStatus,
        approvedAt: Long?,
    )

    fun updateLastSeen(
        id: String,
        at: Long,
    )
}

/** Approval requests that wait for the phone. Ephemeral: empty after a restart. */
interface ApprovalRepository {
    fun get(id: String): ApprovalRequest?

    fun pending(): List<ApprovalRequest>

    fun put(request: ApprovalRequest)

    fun remove(id: String)

    fun clear()
}

/** Open browser sessions. Ephemeral: every session ends when the server stops. */
interface SessionRepository {
    fun get(token: String): Session?

    fun list(): List<Session>

    fun put(session: Session)

    fun remove(token: String)

    fun removeForDevice(deviceId: String)

    fun clear()
}

/** The `server.*` and `backup.reminder_days` settings, typed. */
interface ServerSettingsRepository {
    fun get(): ServerSettings

    fun put(settings: ServerSettings)
}

/** Random values for access control, injectable so tests know the code. Production uses SecureRandom. */
interface AccessRandom {
    /** 6 digits, may start with 0. */
    fun newCode(): String

    /** 32 random bytes as lowercase hex. */
    fun newSecret(): String

    /** Session token, 32 random bytes as lowercase hex. */
    fun newToken(): String
}

/** SHA-256 of a device secret, lowercase hex. A port so `core` makes no platform choices. */
fun interface SecretHasher {
    fun sha256Hex(secret: String): String
}

/** The phone side of an approval: a notification and a dialog. Implemented by the app; tests record the calls. */
interface ApprovalNotifier {
    fun requestArrived(request: ApprovalRequest)

    /** Answered, expired or withdrawn: the notification and dialog go away. */
    fun requestClosed(requestId: String)
}

/** Where changes are announced so the server can push them to browsers. */
interface DomainEventBus {
    fun publish(event: DomainEvent)

    fun events(): Flow<DomainEvent>
}

/** Active IPv4 networks of the phone (US-3.02). Android implements it with NetworkInterface / ConnectivityManager. */
interface NetworkAddressProvider {
    fun current(): List<NetworkAddress>

    /** Emits the new list whenever Wi-Fi, hotspot or the address changes. */
    fun changes(): Flow<List<NetworkAddress>>
}

/** What the Android foreground service implements and the Start-server screen observes. */
interface ServerController {
    val status: StateFlow<ServerStatus>

    /** Starts the server on the configured port. Failed outcomes carry `server.port_busy` or `server.no_network`. */
    suspend fun start(): Outcome<ServerStatus>

    suspend fun stop()
}
