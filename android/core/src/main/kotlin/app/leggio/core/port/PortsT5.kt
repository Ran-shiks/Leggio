package app.leggio.core.port

import java.io.InputStream

/*
 * New in T5. Separate interfaces beside the older ones so locked fakes stay valid.
 */

/**
 * `opId`s of queued changes already applied (`POST /sync` applies each once). Must survive a restart of the server
 * (see the design notes Q1: a small `applied_op` table, or the `setting` table as a fallback).
 */
interface AppliedOpRepository {
    fun has(opId: String): Boolean

    fun record(
        opId: String,
        appliedAt: Long,
    )
}

/**
 * Everything the backup needs from storage, behind one port (Room + `filesDir` in the app, in memory in tests).
 * Paths are relative to the data folder, exactly as in the .zip: `books/<id>.<epub|pdf>`, `covers/<id>.jpg`.
 */
interface BackupStore {
    /**
     * `database.json` text: every persistent table (see T5-notes "database.json"), no sessions, no approval requests.
     * The data layer owns the exact content; core only checks it is present and non-empty.
     */
    fun exportDatabase(): String

    /** Relative paths of every stored book file and cover. */
    fun listFiles(): List<String>

    fun openFile(relativePath: String): InputStream

    /**
     * Starts a restore into a staging area. Nothing of the live data changes until [RestoreSession.commit].
     * Only one session at a time.
     */
    fun beginRestore(): RestoreSession
}

interface RestoreSession {
    /** Stores one file in staging. */
    fun putFile(
        relativePath: String,
        content: InputStream,
    )

    /**
     * Replaces ALL live data (database rows, book files, covers) with the staged files and [databaseJson], as one
     * step: after an exception nothing has changed. Ephemeral state (sessions, approval requests) is not part of it.
     */
    fun commit(databaseJson: String)

    /** Throws the staging area away. Safe to call after [commit]. */
    fun abort()
}

/** The version name written to `manifest.json` (`BuildConfig.VERSION_NAME` in the app, a constant in tests). */
fun interface AppVersionProvider {
    fun appVersion(): String
}

/**
 * The phone's notification and the browsers' warning when the idle timeout is near (US-5.03). The app shows the
 * notification text "The server will stop in 2 minutes" with the action "Keep running"; tests record the calls.
 */
interface IdleNotifier {
    /** [inSeconds] left before the server stops (120 at the first warning). */
    fun warn(inSeconds: Int)

    /** Activity resumed or "Keep running" tapped: the warning goes away. */
    fun clear()
}

/** Android's battery optimisation (US-5.05). The app implements it with PowerManager and system intents; tests use a fake. */
interface BatteryOptimisationAdvisor {
    /** True when Leggio is already excluded from battery optimisation. */
    fun isIgnoringOptimisations(): Boolean

    /** Opens the system request (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`). */
    fun openSystemRequest()

    /** Opens the system battery settings (the link of the warning). */
    fun openSystemSettings()
}
