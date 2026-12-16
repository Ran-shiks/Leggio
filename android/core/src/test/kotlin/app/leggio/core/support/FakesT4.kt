package app.leggio.core.support

import app.leggio.core.model.Annotation
import app.leggio.core.model.ApprovalRequest
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Profile
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ServerSettings
import app.leggio.core.model.Session
import app.leggio.core.port.AccessRandom
import app.leggio.core.port.ApprovalNotifier
import app.leggio.core.port.ApprovalRepository
import app.leggio.core.port.DeviceAccessRepository
import app.leggio.core.port.DomainEventBus
import app.leggio.core.port.GuestStore
import app.leggio.core.port.ProfileRepository
import app.leggio.core.port.SecretHasher
import app.leggio.core.port.ServerSettingsRepository
import app.leggio.core.port.SessionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * One in-memory store behind every port the guest deletion touches: profiles, devices, positions, annotations,
 * colour names, shared shelves and overlay rows. The `*Of` helpers read what is physically left, deleted rows included.
 */
class FakeGuestStore :
    ProfileRepository,
    GuestStore {
    private val profileRows = linkedMapOf<String, Profile>()
    private val deviceRows = linkedMapOf<String, Device>()
    private val stateRows = mutableListOf<ReadingState>()
    private val annotationRows = mutableListOf<Annotation>()
    private val labelRows = linkedMapOf<Pair<String, Int>, String>()
    private val shelfRows = linkedMapOf<String, List<String>>()
    private val overlayRows = linkedMapOf<String, List<String>>()

    // ProfileRepository + GuestProfileRepository
    override fun get(id: String): Profile? = profileRows[id]

    override fun list(): List<Profile> = profileRows.values.toList()

    override fun insert(profile: Profile) {
        profileRows[profile.id] = profile
    }

    override fun update(profile: Profile) {
        profileRows[profile.id] = profile
    }

    override fun delete(profileId: String) {
        profileRows.remove(profileId)
    }

    // Devices: the port view is [devicePort] (its get/list would clash with ProfileRepository)
    fun device(id: String): Device? = deviceRows[id]

    fun devices(): List<Device> = deviceRows.values.toList()

    fun insert(device: Device) {
        deviceRows[device.id] = device
    }

    fun updateStatus(
        id: String,
        status: DeviceStatus,
        approvedAt: Long?,
    ) {
        deviceRows[id] = deviceRows.getValue(id).copy(status = status, approvedAt = approvedAt ?: deviceRows.getValue(id).approvedAt)
    }

    fun updateLastSeen(
        id: String,
        at: Long,
    ) {
        deviceRows[id] = deviceRows.getValue(id).copy(lastSeenAt = at)
    }

    /** Port view: DeviceAccessRepository needs `get(id): Device?` and `list(): List<Device>`; see [devicePort]. */
    val devicePort: DeviceAccessRepository =
        object : DeviceAccessRepository {
            override fun get(id: String): Device? = deviceRows[id]

            override fun list(): List<Device> = deviceRows.values.toList()

            override fun insert(device: Device) = this@FakeGuestStore.insert(device)

            override fun updateStatus(
                id: String,
                status: DeviceStatus,
                approvedAt: Long?,
            ) = this@FakeGuestStore.updateStatus(id, status, approvedAt)

            override fun updateLastSeen(
                id: String,
                at: Long,
            ) = this@FakeGuestStore.updateLastSeen(id, at)
        }

    // GuestShelfAccessRepository
    override fun shelfIds(profileId: String): List<String> = shelfRows[profileId].orEmpty()

    override fun setShelves(
        profileId: String,
        shelfIds: List<String>,
    ) {
        shelfRows[profileId] = shelfIds.distinct()
    }

    override fun profileIdsWithShelf(shelfId: String): List<String> = shelfRows.filterValues { shelfId in it }.keys.toList()

    override fun removeShelf(shelfId: String) {
        shelfRows.keys.toList().forEach { shelfRows[it] = shelfRows.getValue(it) - shelfId }
    }

    // OwnerOverlayRepository
    override fun guestIds(bookId: String): List<String> = overlayRows[bookId].orEmpty()

    override fun setGuests(
        bookId: String,
        guestProfileIds: List<String>,
    ) {
        overlayRows[bookId] = guestProfileIds.distinct()
    }

    override fun removeBook(bookId: String) {
        overlayRows.remove(bookId)
    }

    /** Shared by the shelf-access and overlay ports. */
    override fun removeProfile(profileId: String) {
        shelfRows.remove(profileId)
        overlayRows.keys.toList().forEach { overlayRows[it] = overlayRows.getValue(it) - profileId }
    }

    // DeviceProfileRepository
    override fun devicesOf(profileId: String): List<Device> = deviceRows.values.filter { it.profileId == profileId }

    override fun moveToProfile(
        deviceId: String,
        profileId: String,
    ) {
        deviceRows[deviceId] = deviceRows.getValue(deviceId).copy(profileId = profileId)
    }

    override fun deleteOfProfile(profileId: String) {
        deviceRows.values.removeAll { it.profileId == profileId }
    }

    // ProfileDataRepository
    override fun annotationsOf(profileId: String): List<Annotation> =
        annotationRows.filter {
            it.profileId == profileId &&
                it.deletedAt == null
        }

    override fun deleteAllOf(profileId: String) {
        stateRows.removeAll { it.profileId == profileId }
        annotationRows.removeAll { it.profileId == profileId }
        labelRows.keys.removeAll { it.first == profileId }
    }

    // seeding and inspection
    fun addState(state: ReadingState) {
        stateRows += state
    }

    fun addAnnotation(annotation: Annotation) {
        annotationRows += annotation
    }

    fun addLabel(
        profileId: String,
        color: Int,
        name: String,
    ) {
        labelRows[profileId to color] = name
    }

    fun statesOf(profileId: String): List<ReadingState> = stateRows.filter { it.profileId == profileId }

    fun allAnnotationsOf(profileId: String): List<Annotation> = annotationRows.filter { it.profileId == profileId }

    fun labelsOf(profileId: String): Map<Int, String> = labelRows.filterKeys { it.first == profileId }.mapKeys { it.key.second }

    fun overlayRowsOf(profileId: String): List<String> = overlayRows.filterValues { profileId in it }.keys.toList()
}

class FakeApprovals : ApprovalRepository {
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

class FakeSessions : SessionRepository {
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

class FakeServerSettings : ServerSettingsRepository {
    private var current = ServerSettings()

    override fun get(): ServerSettings = current

    override fun put(settings: ServerSettings) {
        current = settings
    }
}

class SilentNotifier : ApprovalNotifier {
    override fun requestArrived(request: ApprovalRequest) = Unit

    override fun requestClosed(requestId: String) = Unit
}

class CountingRandom : AccessRandom {
    private var n = 0

    override fun newCode(): String = "123456"

    override fun newSecret(): String = "secret-${++n}"

    override fun newToken(): String = "token-${++n}"
}

class PlainHasher : SecretHasher {
    override fun sha256Hex(secret: String): String = "hash:$secret"
}

/** Records every event published. */
class RecordingBus : DomainEventBus {
    val published = mutableListOf<DomainEvent>()

    override fun publish(event: DomainEvent) {
        published += event
    }

    override fun events(): Flow<DomainEvent> = emptyFlow()
}
