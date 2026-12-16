package app.leggio.server.testing

import app.leggio.core.model.BackupReminder
import app.leggio.core.model.BackupSummary
import app.leggio.core.model.Outcome
import app.leggio.core.model.RestoreSummary
import app.leggio.core.port.IdleNotifier
import app.leggio.core.service.IdleState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/*
 * T5 test seams (the design notes "T5 additions"). Bodies marked TODO() are written by the implementer.
 */

/** Records what the phone's notification would show for the idle warning (US-5.03). Real. */
class FakeIdleNotifier : IdleNotifier {
    /** `inSeconds` of every warning, in order. */
    val warnings: MutableList<Int> = java.util.concurrent.CopyOnWriteArrayList()

    /** How many times the warning was cleared (activity resumed or "Keep running"). */
    @Volatile
    var cleared: Int = 0
        private set

    /** The warning currently shown, or null. "The notification shows 'The server will stop in 2 minutes'" = `current == 120`. */
    @Volatile
    var current: Int? = null
        private set

    override fun warn(inSeconds: Int) {
        warnings += inSeconds
        current = inSeconds
    }

    override fun clear() {
        cleared++
        current = null
    }
}

/**
 * Moves the fake clock by [minutes] and runs one idle check (`server.checkIdleNow()`), like the watchdog would do
 * in that time. "28 minutes pass without activity" = `advanceIdleMinutes(28)`.
 */
fun TestServer.advanceIdleMinutes(minutes: Long) {
    clock.advanceMinutes(minutes)
    server.checkIdleNow()
}

/** Same with seconds (a heartbeat every 30 s for 45 minutes = 90 x `advanceIdleSeconds(30)` + `socket.heartbeat()`). */
fun TestServer.advanceIdleSeconds(seconds: Long) {
    clock.advanceMillis(seconds * 1000)
    server.checkIdleNow()
}

/** The idle countdown state now (`deps.idle.check()` without stopping anything). */
fun TestServer.idleState(): IdleState = deps.idle.check()

/** US-5.04, phone side: "I create a backup" / "I restore X". Never over HTTP. */
class BackupPhone internal constructor(
    private val server: TestServer,
) {
    /** The .zip bytes plus the summary. */
    fun create(): Pair<ByteArray, BackupSummary> {
        val out = ByteArrayOutputStream()
        val summary = (server.deps.backup.create(out) as Outcome.Ok).value
        return out.toByteArray() to summary
    }

    fun restore(zip: ByteArray): Outcome<RestoreSummary> = server.deps.backup.restore(ByteArrayInputStream(zip))

    fun reminder(): BackupReminder? = server.deps.backup.reminder()
}

val TestServer.backupPhone: BackupPhone get() = BackupPhone(this)
