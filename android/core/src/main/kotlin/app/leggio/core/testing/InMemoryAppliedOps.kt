package app.leggio.core.testing

import app.leggio.core.port.AppliedOpRepository

/** Applied `opId`s in memory. Used by tests and, until T5-questions Q1 is decided, by the app (lost on process death). */
class InMemoryAppliedOps : AppliedOpRepository {
    private val applied = LinkedHashMap<String, Long>()

    @Synchronized
    override fun has(opId: String): Boolean = opId in applied

    @Synchronized
    override fun record(
        opId: String,
        appliedAt: Long,
    ) {
        applied[opId] = appliedAt
    }
}
