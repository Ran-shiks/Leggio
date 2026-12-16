package app.leggio.server.routes

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Outcome
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Session
import app.leggio.core.model.StopReason
import app.leggio.core.model.SyncChange
import app.leggio.core.model.SyncOp
import app.leggio.core.model.SyncOpResult
import app.leggio.core.model.SyncOpType
import app.leggio.core.model.SyncStatus
import app.leggio.server.ServerContext
import app.leggio.server.ServerJson
import app.leggio.server.api.AnnotationDto
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.ErrorCodes
import app.leggio.server.api.RestoreResultDto
import app.leggio.server.api.SyncDeletePayload
import app.leggio.server.api.SyncOpDto
import app.leggio.server.api.SyncRequestDto
import app.leggio.server.api.SyncResponseDto
import app.leggio.server.api.SyncResultDto
import app.leggio.server.api.SyncStatePayload
import app.leggio.server.api.annotationKind
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveStream
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_OPS = 500
private val SYNC_COLORS = 1..5
private val ZIP = ContentType("application", "zip")

/**
 * T5 routes (contract: the design notes "T5 additions"). Authorisation is NOT checked here
 * (`AuthorizationPolicy`: `POST /sync` any session, backup owner only).
 */
internal fun Route.syncBackupRoutes(context: ServerContext) {
    val deps = context.deps

    post(ApiPaths.SYNC) {
        val session = call.requireSession(context) ?: return@post
        val body =
            runCatching { ServerJson.decodeFromString(SyncRequestDto.serializer(), call.receiveText()) }.getOrNull()
                ?: return@post call.badRequest(context)
        if (body.ops.size > MAX_OPS) return@post call.badRequest(context)
        context.syncLog.add(body.ops.map { it.opId })

        val parsed = body.ops.map { it to parseOp(it, session) }
        val report = deps.sync.apply(session.profileId, session.deviceId, parsed.mapNotNull { it.second }, body.clientTime)
        val applied = report.results.iterator()
        val results =
            parsed.map { (dto, op) ->
                val result = if (op != null) applied.next() else SyncOpResult(dto.opId, SyncStatus.REJECTED, 0, ErrorCodes.BAD_REQUEST)
                SyncResultDto(result.opId, result.status.wire, result.effectiveAt, result.errorCode)
            }
        call.respond(SyncResponseDto(results, report.serverTime, report.clockOffsetMs))
    }

    get(ApiPaths.BACKUP) {
        call.requireSession(context) ?: return@get
        call.response.header(
            HttpHeaders.ContentDisposition,
            "attachment; filename=\"${deps.backup.fileName()}\"",
        )
        call.respondOutputStream(ZIP) { deps.backup.create(this) }
    }

    post(ApiPaths.BACKUP_RESTORE) {
        call.requireSession(context) ?: return@post
        val outcome = withContext(Dispatchers.IO) { deps.backup.restore(call.receiveStream()) }
        when (outcome) {
            is Outcome.Failed -> {
                val key = outcome.message.key
                val (status, code) =
                    when (key) {
                        "backup.not_leggio" -> HttpStatusCode.BadRequest to ErrorCodes.NOT_A_BACKUP
                        "backup.newer_version" -> HttpStatusCode.BadRequest to ErrorCodes.BACKUP_TOO_NEW
                        else -> HttpStatusCode.InternalServerError to "internal_error"
                    }
                call.fail(status, code, context.text(outcome.message))
            }
            is Outcome.Ok -> {
                call.respond(RestoreResultDto(restored = true, restarting = true, bookCount = outcome.value.bookCount))
                deps.bus.publish(DomainEvent.ServerStopping(context.config.stopGraceSeconds, StopReason.STOP))
                deps.onRestored()
            }
        }
    }
}

/** The domain operation for [dto], or null when its type is unknown or its payload does not parse (answered `rejected`). */
private fun parseOp(
    dto: SyncOpDto,
    session: Session,
): SyncOp? {
    val type = SyncOpType.fromWire(dto.type) ?: return null
    val change =
        runCatching {
            when (type) {
                SyncOpType.ANNOTATION_UPSERT -> upsert(ServerJson.decodeFromJsonElement(AnnotationDto.serializer(), dto.payload), session)
                SyncOpType.ANNOTATION_DELETE -> {
                    val p = ServerJson.decodeFromJsonElement(SyncDeletePayload.serializer(), dto.payload)
                    SyncChange.AnnotationDelete(p.id, p.bookId)
                }
                SyncOpType.STATE_PUT -> statePut(ServerJson.decodeFromJsonElement(SyncStatePayload.serializer(), dto.payload))
            }
        }.getOrNull() ?: return null
    return SyncOp(dto.opId, change, dto.clientUpdatedAt)
}

private fun upsert(
    body: AnnotationDto,
    session: Session,
): SyncChange? {
    val kind = annotationKind(body.kind) ?: return null
    if (body.id.isBlank() || (kind == AnnotationKind.HIGHLIGHT && body.color !in SYNC_COLORS)) return null
    return SyncChange.AnnotationUpsert(
        Annotation(
            id = body.id,
            bookId = body.bookId,
            profileId = session.profileId,
            kind = kind,
            color = body.color,
            locatorJson = body.locator.toString(),
            quote = body.quote,
            note = body.note?.ifBlank { null },
            createdAt = body.createdAt,
            updatedAt = body.updatedAt,
            deletedAt = null,
            updatedByDeviceId = session.deviceId,
        ),
    )
}

private fun statePut(p: SyncStatePayload): SyncChange? {
    if (p.progression !in 0.0..1.0) return null
    val status = p.status?.let { wire -> ReadingStatus.entries.firstOrNull { it.name.equals(wire, ignoreCase = true) } }
    if (p.status != null && status == null) return null
    return SyncChange.StatePut(p.bookId, p.locator.toString(), p.progression, status)
}
