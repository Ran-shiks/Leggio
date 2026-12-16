package app.leggio.data.repo

import app.leggio.core.model.ApprovalRequest
import app.leggio.core.model.ServerSettings
import app.leggio.core.model.Session
import app.leggio.core.port.ApprovalRepository
import app.leggio.core.port.ServerSettingsRepository
import app.leggio.core.port.SessionRepository
import app.leggio.core.port.SettingRepository
import java.util.concurrent.ConcurrentHashMap

/** Approval requests live only while the server runs: kept in memory, empty after a restart of the process. */
class MemoryApprovalRepository : ApprovalRepository {
    private val rows = ConcurrentHashMap<String, ApprovalRequest>()

    override fun get(id: String): ApprovalRequest? = rows[id]

    override fun pending(): List<ApprovalRequest> = rows.values.sortedBy { it.createdAt }

    override fun put(request: ApprovalRequest) {
        rows[request.id] = request
    }

    override fun remove(id: String) {
        rows.remove(id)
    }

    override fun clear() = rows.clear()
}

/** Browser sessions end when the server stops: kept in memory only. */
class MemorySessionRepository : SessionRepository {
    private val rows = ConcurrentHashMap<String, Session>()

    override fun get(token: String): Session? = rows[token]

    override fun list(): List<Session> = rows.values.sortedBy { it.createdAt }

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

/** The five server settings, stored as text in the `setting` table under their contract keys. */
class RoomServerSettingsRepository(
    private val store: SettingRepository,
) : ServerSettingsRepository {
    override fun get(): ServerSettings {
        val d = ServerSettings()

        fun int(
            key: String,
            default: Int,
        ) = store.get(key)?.toIntOrNull() ?: default
        return ServerSettings(
            port = int("server.port", d.port),
            idleTimeoutMin = int("server.idle_timeout_min", d.idleTimeoutMin),
            maxClients = int("server.max_clients", d.maxClients),
            maxUploadMb = int("server.max_upload_mb", d.maxUploadMb),
            backupReminderDays = int("backup.reminder_days", d.backupReminderDays),
        )
    }

    override fun put(settings: ServerSettings) {
        store.put("server.port", settings.port.toString())
        store.put("server.idle_timeout_min", settings.idleTimeoutMin.toString())
        store.put("server.max_clients", settings.maxClients.toString())
        store.put("server.max_upload_mb", settings.maxUploadMb.toString())
        store.put("backup.reminder_days", settings.backupReminderDays.toString())
    }
}
