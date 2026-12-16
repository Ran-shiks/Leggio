package app.leggio.data.repo

import app.leggio.core.port.AppliedOpRepository
import app.leggio.data.db.AppliedOpEntity
import app.leggio.data.db.LeggioDatabase

/** Applied sync `opId`s in the `applied_op` table: they survive a restart of the server and of the app. */
class RoomAppliedOpRepository(
    private val database: LeggioDatabase,
) : AppliedOpRepository {
    override fun has(opId: String): Boolean = database.appliedOps().has(opId)

    override fun record(
        opId: String,
        appliedAt: Long,
    ) = database.appliedOps().insert(AppliedOpEntity(opId, appliedAt))
}
