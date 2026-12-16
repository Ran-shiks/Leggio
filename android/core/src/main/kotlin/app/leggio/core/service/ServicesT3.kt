package app.leggio.core.service

import app.leggio.core.model.AccessError
import app.leggio.core.model.ApprovalChoice
import app.leggio.core.model.ApprovalRequest
import app.leggio.core.model.ApprovalStatus
import app.leggio.core.model.BookSource
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceInfo
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.JoinAttempt
import app.leggio.core.model.JoinResult
import app.leggio.core.model.Message
import app.leggio.core.model.NetworkAddress
import app.leggio.core.model.NetworkKind
import app.leggio.core.model.Outcome
import app.leggio.core.model.RequestPoll
import app.leggio.core.model.Role
import app.leggio.core.model.ServerAddress
import app.leggio.core.model.ServerSettings
import app.leggio.core.model.Session
import app.leggio.core.model.UploadResult
import app.leggio.core.port.AccessRandom
import app.leggio.core.port.ApprovalNotifier
import app.leggio.core.port.ApprovalRepository
import app.leggio.core.port.BookFileStore
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.DeviceAccessRepository
import app.leggio.core.port.DomainEventBus
import app.leggio.core.port.IdGenerator
import app.leggio.core.port.PdfInspector
import app.leggio.core.port.SecretHasher
import app.leggio.core.port.ServerSettingsRepository
import app.leggio.core.port.SessionRepository
import app.leggio.core.port.ShelfRepository
import java.io.InputStream
import java.security.MessageDigest

/**
 * Entry rules (DESIGN.md "Sicurezza e accessi", US-3.03, 3.04, 3.12). All times come from the injected [Clock].
 *
 * Phone-side methods ([approveAsAdmin], [reject], [pendingRequests]) are NOT reachable over HTTP:
 * the server has no route for them.
 */
class AccessService(
    private val devices: DeviceAccessRepository,
    private val approvals: ApprovalRepository,
    private val sessions: SessionRepository,
    private val settings: ServerSettingsRepository,
    private val notifier: ApprovalNotifier,
    private val random: AccessRandom,
    private val hasher: SecretHasher,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    private class Attempts(
        var wrong: Int = 0,
        var blockedUntil: Long = 0,
    )

    private val lock = Any()
    private var code: String? = null
    private val attempts = HashMap<String, Attempts>()

    /** Server start: makes a new code, forgets sessions, requests and blocked addresses. Returns the code. */
    fun startServer(): String =
        synchronized(lock) {
            closeAll()
            attempts.clear()
            random.newCode().also { code = it }
        }

    /** Server stop: closes every session and drops pending requests. */
    fun stopServer(): Unit =
        synchronized(lock) {
            closeAll()
            attempts.clear()
            code = null
        }

    private fun closeAll() {
        sessions.clear()
        approvals.pending().filter { it.status == ApprovalStatus.PENDING }.forEach { notifier.requestClosed(it.id) }
        approvals.clear()
    }

    fun currentCode(): String? = synchronized(lock) { code }

    /**
     * `POST /auth/join`. Order: blocked address (too_many_attempts) > wrong code (counts toward 5 per address,
     * block 5 minutes) > known device with the right secret and status approved (limit check, then session)
     * > anything else, including revoked devices and wrong secrets, is a new device: approval request.
     */
    fun join(
        attempt: JoinAttempt,
        remoteAddress: String,
    ): JoinResult =
        synchronized(lock) {
            val now = clock.now()
            val record = attempts.getOrPut(remoteAddress) { Attempts() }
            if (record.blockedUntil > now) return refused(AccessError.TOO_MANY_ATTEMPTS)
            if (record.blockedUntil != 0L) {
                record.blockedUntil = 0
                record.wrong = 0
            }
            val current = code
            if (current == null || !sameText(current, attempt.code.trim())) {
                record.wrong++
                if (record.wrong >= MAX_WRONG_CODES) {
                    record.blockedUntil = now + BLOCK_MS
                    record.wrong = 0
                }
                return refused(AccessError.WRONG_CODE)
            }
            expireStale()
            val known = knownDevice(attempt)
            if (known != null) {
                val max = settings.get().maxClients
                val others = sessions.list().filter { it.deviceId != known.id }
                if (others.size >= max) {
                    return JoinResult.Refused(
                        AccessError.TOO_MANY_DEVICES,
                        Message(AccessError.TOO_MANY_DEVICES.key, mapOf("max" to max.toString())),
                    )
                }
                return JoinResult.Entered(openSession(known))
            }
            newDevice(attempt, remoteAddress, now)
        }

    private fun refused(error: AccessError) = JoinResult.Refused(error, Message(error.key))

    private fun sameText(
        a: String,
        b: String,
    ) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun knownDevice(attempt: JoinAttempt): Device? {
        val id = attempt.deviceId ?: return null
        val secret = attempt.deviceSecret ?: return null
        val device = devices.get(id) ?: return null
        val hash = device.secretHash ?: return null
        if (device.status != DeviceStatus.APPROVED) return null
        return if (sameText(hash, hasher.sha256Hex(secret))) device else null
    }

    private fun newDevice(
        attempt: JoinAttempt,
        remoteAddress: String,
        now: Long,
    ): JoinResult {
        val label =
            (attempt.label ?: attempt.name)
                .orEmpty()
                .trim()
                .take(MAX_LABEL_CHARS)
                .ifEmpty { DEFAULT_LABEL }
        val deviceId = ids.newId()
        val secret = random.newSecret()
        devices.insert(Device(deviceId, OWNER_PROFILE_ID, label, hasher.sha256Hex(secret), DeviceStatus.PENDING, null, now, null, null))
        val request =
            ApprovalRequest(
                id = ids.newId(),
                deviceId = deviceId,
                label = label,
                remoteAddress = remoteAddress,
                createdAt = now,
                expiresAt = now + ApprovalRequest.LIFETIME_MS,
                status = ApprovalStatus.PENDING,
            )
        approvals.put(request)
        notifier.requestArrived(request)
        return JoinResult.Waiting(request.id, deviceId, secret)
    }

    private fun roleOf(profileId: String) = if (profileId == OWNER_PROFILE_ID) Role.OWNER else Role.GUEST

    private fun openSession(device: Device): Session {
        sessions.removeForDevice(device.id)
        val now = clock.now()
        val session = Session(random.newToken(), device.id, device.profileId, roleOf(device.profileId), now)
        sessions.put(session)
        devices.updateLastSeen(device.id, now)
        return session
    }

    /** Marks requests whose time ran out as expired and closes them on the phone. */
    private fun expireStale() {
        val now = clock.now()
        approvals.pending().filter { it.status == ApprovalStatus.PENDING && now >= it.expiresAt }.forEach {
            approvals.put(it.copy(status = ApprovalStatus.EXPIRED))
            notifier.requestClosed(it.id)
        }
    }

    /** `GET /auth/requests/{id}`: approved opens the session (once), rejected and expired are final. */
    fun poll(
        requestId: String,
        remoteAddress: String,
    ): RequestPoll =
        synchronized(lock) {
            expireStale()
            val request = approvals.get(requestId)
            if (request == null || request.remoteAddress != remoteAddress) {
                return RequestPoll.Refused(AccessError.NOT_FOUND, Message(AccessError.NOT_FOUND.key))
            }
            when (request.status) {
                ApprovalStatus.PENDING -> RequestPoll.Pending
                ApprovalStatus.APPROVED -> {
                    approvals.remove(requestId)
                    val device = checkNotNull(devices.get(request.deviceId))
                    RequestPoll.Approved(openSession(device))
                }
                ApprovalStatus.REJECTED -> {
                    approvals.remove(requestId)
                    RequestPoll.Rejected(Message(AccessError.REQUEST_REJECTED.key))
                }
                ApprovalStatus.EXPIRED -> {
                    approvals.remove(requestId)
                    RequestPoll.Expired(Message(AccessError.REQUEST_EXPIRED.key))
                }
            }
        }

    fun logout(token: String): Unit = synchronized(lock) { sessions.remove(token) }

    /** Cookie lookup; also refreshes `last_seen_at`. Null when unknown, revoked or the server was restarted. */
    fun session(token: String): Session? =
        synchronized(lock) {
            val session = sessions.get(token) ?: return null
            val device = devices.get(session.deviceId)
            if (device == null || device.status != DeviceStatus.APPROVED) {
                sessions.remove(token)
                return null
            }
            val now = clock.now()
            val seen = device.lastSeenAt
            if (seen == null || now - seen > SEEN_REFRESH_MS) devices.updateLastSeen(device.id, now)
            session
        }

    // ---- phone side only ----

    fun pendingRequests(): List<ApprovalRequest> =
        synchronized(lock) {
            expireStale()
            approvals.pending().filter { it.status == ApprovalStatus.PENDING }
        }

    /** Approve as admin: the device joins profile "owner". [choice] exists for T4 (guest). */
    fun approveAsAdmin(
        requestId: String,
        choice: ApprovalChoice = ApprovalChoice.ADMIN,
    ): Outcome<Unit> =
        synchronized(lock) {
            val request = openRequest(requestId) ?: return Outcome.Failed(Message(AccessError.NOT_FOUND.key))
            devices.updateStatus(request.deviceId, DeviceStatus.APPROVED, clock.now())
            approvals.put(request.copy(status = ApprovalStatus.APPROVED))
            notifier.requestClosed(request.id)
            Outcome.Ok(Unit)
        }

    /**
     * T4 hook for [GuestService.approveAsGuest]: approves the request like [approveAsAdmin] but binds the device to
     * [profileId] (a guest profile) instead of "owner". The device row must already belong to [profileId]
     * ([GuestService.approveAsGuest] moves it first); the session opened later carries that profile and its role.
     */
    fun approveForProfile(
        requestId: String,
        profileId: String,
    ): Outcome<Unit> =
        synchronized(lock) {
            val request = openRequest(requestId) ?: return Outcome.Failed(Message(AccessError.NOT_FOUND.key))
            val device = devices.get(request.deviceId)
            if (device == null || device.profileId != profileId) return Outcome.Failed(Message(AccessError.NOT_FOUND.key))
            devices.updateStatus(request.deviceId, DeviceStatus.APPROVED, clock.now())
            approvals.put(request.copy(status = ApprovalStatus.APPROVED))
            notifier.requestClosed(request.id)
            Outcome.Ok(Unit)
        }

    fun reject(requestId: String): Outcome<Unit> =
        synchronized(lock) {
            val request = openRequest(requestId) ?: return Outcome.Failed(Message(AccessError.NOT_FOUND.key))
            approvals.put(request.copy(status = ApprovalStatus.REJECTED))
            notifier.requestClosed(request.id)
            Outcome.Ok(Unit)
        }

    private fun openRequest(requestId: String): ApprovalRequest? {
        expireStale()
        return approvals.get(requestId)?.takeIf { it.status == ApprovalStatus.PENDING }
    }

    fun connectedCount(): Int =
        synchronized(lock) {
            sessions
                .list()
                .map { it.deviceId }
                .distinct()
                .size
        }

    private companion object {
        const val MAX_WRONG_CODES = 5
        const val BLOCK_MS = 5 * 60 * 1000L
        const val SEEN_REFRESH_MS = 30 * 1000L
        const val DEFAULT_LABEL = "Browser"
        const val MAX_LABEL_CHARS = 60
    }
}

/** US-3.05: list and revoke. Revoking closes the session, publishes `session.revoked`, sets the status `revoked`. */
class DeviceService(
    private val devices: DeviceAccessRepository,
    private val sessions: SessionRepository,
    private val bus: DomainEventBus,
    private val clock: Clock,
) {
    /** Browsers that were approved at some time (not the phone itself, not requests still waiting). */
    fun list(): List<DeviceInfo> {
        val connected = sessions.list().map { it.deviceId }.toSet()
        return devices
            .list()
            .filter { it.id != LOCAL_DEVICE_ID && it.status != DeviceStatus.PENDING }
            .map {
                DeviceInfo(
                    id = it.id,
                    label = it.label,
                    profileId = it.profileId,
                    role = if (it.profileId == OWNER_PROFILE_ID) Role.OWNER else Role.GUEST,
                    status = it.status,
                    createdAt = it.createdAt,
                    lastSeenAt = it.lastSeenAt,
                    connected = it.id in connected,
                )
            }
    }

    fun revoke(deviceId: String): Outcome<Unit> {
        val device = devices.get(deviceId)
        if (device == null || deviceId == LOCAL_DEVICE_ID) return Outcome.Failed(Message("error.not_found"))
        devices.updateStatus(deviceId, DeviceStatus.REVOKED, null)
        sessions.removeForDevice(deviceId)
        bus.publish(DomainEvent.SessionRevoked(deviceId))
        return Outcome.Ok(Unit)
    }
}

/** Reads and validates the server settings (port 1024..65535, limits at least 1). */
class ServerSettingsService(
    private val repository: ServerSettingsRepository,
) {
    fun get(): ServerSettings = repository.get()

    /** Validates every field (a reminder of 0 means off); the first failing one names the message. */
    fun update(settings: ServerSettings): Outcome<ServerSettings> {
        val failing =
            SETTING_RANGES.keys.firstOrNull { key ->
                val value = valueOf(settings, key)
                value !in SETTING_RANGES.getValue(key) && !(key == REMINDER && value == 0)
            }
        if (failing != null) return Outcome.Failed(Message(errorKey(failing)))
        repository.put(settings)
        return Outcome.Ok(settings)
    }

    /** US-3.14: sets one setting by its key; out of range it fails with its message and stores nothing. */
    fun set(
        key: String,
        value: Int,
    ): Outcome<ServerSettings> {
        val range = SETTING_RANGES[key] ?: return Outcome.Failed(Message("server.settings.invalid"))
        if (value !in range) return Outcome.Failed(Message(errorKey(key)))
        val current = repository.get()
        val updated =
            when (key) {
                PORT -> current.copy(port = value)
                IDLE -> current.copy(idleTimeoutMin = value)
                CLIENTS -> current.copy(maxClients = value)
                UPLOAD -> current.copy(maxUploadMb = value)
                else -> current.copy(backupReminderDays = value)
            }
        repository.put(updated)
        return Outcome.Ok(updated)
    }

    companion object {
        const val PORT = "server.port"
        const val IDLE = "server.idle_timeout_min"
        const val CLIENTS = "server.max_clients"
        const val UPLOAD = "server.max_upload_mb"
        const val REMINDER = "backup.reminder_days"

        /** Allowed values per setting key (US-3.14). */
        val SETTING_RANGES: Map<String, IntRange> =
            linkedMapOf(PORT to 1024..65535, IDLE to 5..240, CLIENTS to 1..20, UPLOAD to 10..2000, REMINDER to 1..365)

        /** Message key of the error shown when [key] is out of range. */
        fun errorKey(key: String): String =
            "server.settings.error." +
                when (key) {
                    PORT -> "port"
                    IDLE -> "idle_timeout"
                    CLIENTS -> "max_clients"
                    UPLOAD -> "max_upload"
                    else -> "reminder_days"
                }

        private fun valueOf(
            settings: ServerSettings,
            key: String,
        ): Int =
            when (key) {
                PORT -> settings.port
                IDLE -> settings.idleTimeoutMin
                CLIENTS -> settings.maxClients
                UPLOAD -> settings.maxUploadMb
                else -> settings.backupReminderDays
            }
    }
}

/** US-3.02: turns the phone's networks into labelled URLs. */
class ServerAddressService {
    fun addresses(
        networks: List<NetworkAddress>,
        port: Int,
    ): List<ServerAddress> =
        networks
            .sortedBy { if (it.kind == NetworkKind.WIFI) 0 else 1 }
            .map { ServerAddress("http://${it.host}:$port", it.kind) }
}

/** US-3.10: `POST /books`. Source is `upload`, size limit from `server.max_upload_mb`, duplicates by SHA-256. */
class UploadService(
    private val books: BookRepository,
    private val shelves: ShelfRepository,
    private val files: BookFileStore,
    private val pdf: PdfInspector,
    private val settings: ServerSettingsRepository,
    private val bus: DomainEventBus,
    private val clock: Clock,
    private val ids: IdGenerator,
    private val currentProfileId: String = OWNER_PROFILE_ID,
) {
    fun upload(
        fileName: String,
        sizeBytes: Long,
        open: () -> InputStream,
        shelfId: String?,
        profileId: String = currentProfileId,
    ): UploadResult {
        val importer = ImportService(books, files, pdf, clock, ids, profileId)
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (extension != "epub" && extension != "pdf") {
            return UploadResult.UnsupportedFormat(Message("upload.unsupported_format", mapOf("file" to fileName)))
        }
        val maxMb = settings.get().maxUploadMb
        if (sizeBytes > maxMb.toLong() * BYTES_PER_MB) {
            return UploadResult.TooLarge(maxMb, Message("upload.too_large", mapOf("max" to maxMb.toString())))
        }
        books.findBySha256(sha256(open))?.let {
            return UploadResult.Duplicate(it, Message("import.duplicate", mapOf("title" to it.title)))
        }
        return when (val result = importer.import(listOf(ImportCandidate(fileName, open)), BookSource.UPLOAD).results.single()) {
            is ImportResult.Imported -> {
                if (shelfId != null && shelves.list().any { it.id == shelfId }) shelves.setBookShelves(result.book.id, listOf(shelfId))
                bus.publish(DomainEvent.LibraryChanged(profileId))
                UploadResult.Created(result.book)
            }
            is ImportResult.Skipped -> {
                val existing = if (result.reason == SkipReason.DUPLICATE) books.findBySha256(sha256(open)) else null
                if (existing != null) UploadResult.Duplicate(existing, result.message) else UploadResult.UnsupportedFormat(result.message)
            }
        }
    }

    private fun sha256(open: () -> InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        open().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val BYTES_PER_MB = 1024L * 1024L
        const val BUFFER = 64 * 1024
    }
}
