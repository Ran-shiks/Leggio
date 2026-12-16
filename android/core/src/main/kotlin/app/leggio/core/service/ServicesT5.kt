package app.leggio.core.service

import app.leggio.core.model.BACKUP_FORMAT_VERSION
import app.leggio.core.model.BackupCheck
import app.leggio.core.model.BackupEntries
import app.leggio.core.model.BackupManifest
import app.leggio.core.model.BackupReminder
import app.leggio.core.model.BackupSummary
import app.leggio.core.model.CatalogReport
import app.leggio.core.model.DomainEvent
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.RestoreSummary
import app.leggio.core.model.StopReason
import app.leggio.core.model.SyncChange
import app.leggio.core.model.SyncOp
import app.leggio.core.model.SyncOpResult
import app.leggio.core.model.SyncReport
import app.leggio.core.model.SyncStatus
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.port.AppVersionProvider
import app.leggio.core.port.AppliedOpRepository
import app.leggio.core.port.BackupStore
import app.leggio.core.port.BatteryOptimisationAdvisor
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.DeviceAccessRepository
import app.leggio.core.port.DomainEventBus
import app.leggio.core.port.IdleNotifier
import app.leggio.core.port.ProfileRepository
import app.leggio.core.port.ReadingStateRepository
import app.leggio.core.port.RestoreSession
import app.leggio.core.port.ServerSettingsRepository
import app.leggio.core.port.SettingRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.File
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Seconds between the idle warning and the stop (US-5.03: "2 minutes before"). */
const val IDLE_WARNING_SECONDS = 120

/** `setting` keys written by T5 (the other `backup.*` and `server.*` keys exist since T1). */
object SettingKeys {
    const val BACKUP_LAST_AT = "backup.last_at"
    const val BATTERY_EXPLAINED = "battery.explained"
}

/**
 * Measures how far a browser's clock is from the phone's (DESIGN.md "Orologi diversi"). Every heartbeat carries the
 * browser's `clientTime`; the offset is `serverNow - clientTime` of the latest heartbeat of that device. Kept in
 * memory (heartbeats arrive every 30 s). A device never heard from has offset 0.
 */
class ClockOffsetTracker(
    private val clock: Clock,
) {
    private val offsets = ConcurrentHashMap<String, Long>()

    /** Records a heartbeat of [deviceId] sent when the browser's clock read [browserNow] (epoch ms). */
    fun record(
        deviceId: String,
        browserNow: Long,
    ) {
        offsets[deviceId] = clock.now() - browserNow
    }

    /** Milliseconds to add to the browser's times: positive when the browser is behind the phone. */
    fun offsetOf(deviceId: String): Long = offsets[deviceId] ?: 0L

    /** `clientTime + offsetOf(deviceId)`. */
    fun correct(
        deviceId: String,
        clientTime: Long,
    ): Long = clientTime + offsetOf(deviceId)
}

/**
 * US-5.01, US-5.02: applies the browser's offline queue.
 *
 * Rules (the design notes "Sync model"):
 * 1. An `opId` already in [AppliedOpRepository] answers DUPLICATE and changes nothing; every other op is recorded
 *    after it was handled (APPLIED, SUPERSEDED or REJECTED), so a resend never changes anything.
 * 2. effectiveAt = [ClockOffsetTracker.correct] of `clientUpdatedAt`, capped at the server's `now` (a clock
 *    that runs ahead never wins against the future).
 * 3. The most recent change wins: an op applies only when effectiveAt is greater than or equal to the stored
 *    `updatedAt` of the row it touches (annotation: `updatedAt`, a deletion counts as `deletedAt`; reading state:
 *    `updatedAt`), otherwise SUPERSEDED. Ties go to the incoming op. Deletions are changes like the others: a newer
 *    edit after a deletion brings the annotation back (`deletedAt = null`), a newer deletion removes it.
 * 4. Applied ops publish the matching [DomainEvent] so the phone and other browsers update.
 * 5. Ops on a book the profile cannot see, or on another profile's annotation, are REJECTED `not_found`.
 */
class SyncService(
    private val annotations: AnnotationRepository,
    private val states: ReadingStateRepository,
    @Suppress("unused") private val books: BookRepository,
    private val visibility: BookVisibility,
    private val appliedOps: AppliedOpRepository,
    private val offsets: ClockOffsetTracker,
    private val devices: DeviceAccessRepository,
    private val bus: DomainEventBus,
    private val clock: Clock,
) {
    private val lock = Any()

    /** Applies [ops] in the given order for the session's profile and device. One result per op, same order. */
    fun apply(
        profileId: String,
        deviceId: String,
        ops: List<SyncOp>,
        requestClientTime: Long? = null,
    ): SyncReport {
        val now = clock.now()
        // The request carries the browser clock: measure the offset first, so queued ops are always corrected.
        if (requestClientTime != null) offsets.record(deviceId, requestClientTime)
        val results =
            synchronized(lock) {
                ops.map { op ->
                    val effective = minOf(offsets.correct(deviceId, op.clientUpdatedAt), now)
                    if (appliedOps.has(op.opId)) {
                        SyncOpResult(op.opId, SyncStatus.DUPLICATE, effective)
                    } else {
                        handle(profileId, deviceId, op, effective).also { appliedOps.record(op.opId, now) }
                    }
                }
            }
        return SyncReport(results, now, offsets.offsetOf(deviceId))
    }

    private fun handle(
        profileId: String,
        deviceId: String,
        op: SyncOp,
        effective: Long,
    ): SyncOpResult {
        fun result(
            status: SyncStatus,
            error: String? = null,
        ) = SyncOpResult(op.opId, status, if (status == SyncStatus.REJECTED) 0 else effective, error)
        return when (val change = op.change) {
            is SyncChange.AnnotationUpsert -> {
                val annotation = change.annotation
                val existing = annotations.get(annotation.id)
                when {
                    !visibility.canSee(profileId, annotation.bookId) -> result(SyncStatus.REJECTED, NOT_FOUND)
                    existing != null && existing.profileId != profileId -> result(SyncStatus.REJECTED, NOT_FOUND)
                    existing != null && effective < existing.updatedAt -> result(SyncStatus.SUPERSEDED)
                    else -> {
                        val created = existing?.createdAt ?: minOf(offsets.correct(deviceId, annotation.createdAt), effective)
                        val saved =
                            annotation.copy(
                                profileId = profileId,
                                createdAt = created,
                                updatedAt = effective,
                                deletedAt = null,
                                updatedByDeviceId = deviceId,
                            )
                        annotations.upsert(saved)
                        bus.publish(DomainEvent.AnnotationChanged(saved))
                        result(SyncStatus.APPLIED)
                    }
                }
            }
            is SyncChange.AnnotationDelete -> {
                val existing = annotations.get(change.annotationId)
                when {
                    !visibility.canSee(profileId, change.bookId) -> result(SyncStatus.REJECTED, NOT_FOUND)
                    existing == null || existing.profileId != profileId || existing.bookId != change.bookId ->
                        result(SyncStatus.REJECTED, NOT_FOUND)
                    effective < existing.updatedAt -> result(SyncStatus.SUPERSEDED)
                    existing.deletedAt != null -> result(SyncStatus.APPLIED)
                    else -> {
                        annotations.upsert(existing.copy(deletedAt = effective, updatedAt = effective, updatedByDeviceId = deviceId))
                        bus.publish(DomainEvent.AnnotationDeleted(existing.id, existing.bookId, profileId))
                        result(SyncStatus.APPLIED)
                    }
                }
            }
            is SyncChange.StatePut -> {
                val existing = states.get(profileId, change.bookId)
                when {
                    !visibility.canSee(profileId, change.bookId) -> result(SyncStatus.REJECTED, NOT_FOUND)
                    existing != null && effective < existing.updatedAt -> result(SyncStatus.SUPERSEDED)
                    else -> {
                        val status = change.status ?: statusFor(existing, change.progression)
                        states.upsert(
                            ReadingState(
                                profileId,
                                change.bookId,
                                change.locatorJson,
                                change.progression,
                                status,
                                effective,
                                effective,
                                deviceId,
                            ),
                        )
                        bus.publish(
                            DomainEvent.StateChanged(
                                profileId,
                                change.bookId,
                                change.locatorJson,
                                change.progression,
                                deviceId,
                                devices.get(deviceId)?.label.orEmpty(),
                            ),
                        )
                        result(SyncStatus.APPLIED)
                    }
                }
            }
        }
    }

    private fun statusFor(
        existing: ReadingState?,
        progression: Double,
    ): ReadingStatus =
        when {
            progression >= FINISHED_FROM -> ReadingStatus.FINISHED
            existing == null || existing.status == ReadingStatus.TO_READ -> ReadingStatus.READING
            else -> existing.status
        }

    /** Called for each heartbeat that carries `clientTime`. */
    fun recordHeartbeat(
        deviceId: String,
        browserNow: Long,
    ) = offsets.record(deviceId, browserNow)

    /** The offset in use for the device (for tests and the sync answer). */
    fun clockOffsetMs(deviceId: String): Long = offsets.offsetOf(deviceId)

    private companion object {
        const val NOT_FOUND = "not_found"
        const val FINISHED_FROM = 0.99
    }
}

/** Where the server is in the idle countdown. */
sealed interface IdleState {
    /** More than [IDLE_WARNING_SECONDS] left. */
    data object Active : IdleState

    /** The warning was given; [secondsLeft] until the stop. */
    data class Warning(
        val secondsLeft: Int,
    ) : IdleState

    /** The timeout is over: the caller stops the server with reason `idle`. */
    data object Expired : IdleState
}

/**
 * US-5.03. Time only through [Clock], never sleeps: the server calls [check] every few seconds (and tests call it
 * after advancing the fake clock).
 *
 * - Activity = [touch]: any authenticated request, any heartbeat (with or without a book), a started server.
 * - Timeout = `server.idle_timeout_min` read at every [check] (changing the setting applies at once, counting from
 *   the last activity, not from the change).
 * - First [check] with at most [IDLE_WARNING_SECONDS] left: `bus.publish(ServerStopping(120, IDLE))` ONCE per idle
 *   period and `notifier.warn(secondsLeft)`. With a timeout of 2 minutes or less the warning comes at the start.
 * - [touch] or [keepRunning] after a warning: `notifier.clear()` and the countdown restarts from zero.
 * - Expired: `check()` returns [IdleState.Expired] (does not stop anything itself).
 */
class IdleShutdownService(
    private val clock: Clock,
    private val settings: ServerSettingsRepository,
    private val bus: DomainEventBus,
    private val notifier: IdleNotifier,
) {
    private val lock = Any()
    private var lastActivity = clock.now()
    private var warned = false

    fun touch() {
        val wasWarned =
            synchronized(lock) {
                lastActivity = clock.now()
                warned.also { warned = false }
            }
        if (wasWarned) notifier.clear()
    }

    /** The "Keep running" action of the notification (same effect as [touch], plus it always clears the warning). */
    fun keepRunning() {
        synchronized(lock) {
            lastActivity = clock.now()
            warned = false
        }
        notifier.clear()
    }

    fun check(): IdleState {
        val timeoutMs = settings.get().idleTimeoutMin * MINUTE_MS
        var firstWarning = false
        val leftMs: Long
        synchronized(lock) {
            leftMs = timeoutMs - (clock.now() - lastActivity)
            if (leftMs in 1..WARNING_MS && !warned) {
                warned = true
                firstWarning = true
            }
        }
        if (leftMs <= 0) return IdleState.Expired
        if (leftMs > WARNING_MS) return IdleState.Active
        if (firstWarning) {
            bus.publish(DomainEvent.ServerStopping(IDLE_WARNING_SECONDS, StopReason.IDLE))
            notifier.warn(IDLE_WARNING_SECONDS)
        }
        return IdleState.Warning(((leftMs + MS_ROUNDING) / 1000).toInt())
    }

    /** Epoch ms of the last activity. */
    fun lastActivityAt(): Long = synchronized(lock) { lastActivity }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val WARNING_MS = IDLE_WARNING_SECONDS * 1000L
        const val MS_ROUNDING = 999L
    }
}

/**
 * US-5.04. One `.zip` with everything (layout in the design notes "Backup format").
 *
 * - [create] sets `backup.last_at` to now BEFORE exporting, so the backup carries it.
 * - [restore] reads the zip once, in entry order: validates `manifest.json` first (not Leggio -> `backup.not_leggio`,
 *   newer format -> `backup.newer_version`), stages the files under `books/` and `covers/`, then commits `database.json` through
 *   [RestoreSession.commit]. On any failure nothing of the live data has changed.
 *   Sessions and approval requests are not touched here: the caller restarts the server afterwards.
 */
class BackupService(
    private val store: BackupStore,
    private val settings: SettingRepository,
    private val serverSettings: ServerSettingsRepository,
    private val profiles: ProfileRepository,
    private val version: AppVersionProvider,
    private val clock: Clock,
) {
    /** `leggio-backup-YYYY-MM-DD.zip`, the date in UTC from the clock. */
    fun fileName(): String = "leggio-backup-${Instant.ofEpochMilli(clock.now()).atZone(ZoneOffset.UTC).toLocalDate()}.zip"

    fun create(output: OutputStream): Outcome<BackupSummary> {
        val now = clock.now()
        return try {
            settings.put(SettingKeys.BACKUP_LAST_AT, now.toString())
            val counter = CountingOutputStream(output)
            val manifest = BackupManifest(BACKUP_FORMAT_VERSION, version.appVersion(), now)
            var bookCount = 0
            val zip = ZipOutputStream(counter)
            zip.putNextEntry(ZipEntry(BackupEntries.MANIFEST))
            zip.write(manifestJson(manifest).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(BackupEntries.DATABASE))
            zip.write(store.exportDatabase().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (path in store.listFiles()) {
                // A book whose file vanished is skipped; its row stays in database.json.
                val content = runCatching { store.openFile(path) }.getOrNull() ?: continue
                zip.putNextEntry(ZipEntry(path))
                content.use { it.copyTo(zip) }
                zip.closeEntry()
                if (path.startsWith(BackupEntries.BOOKS_DIR)) bookCount++
            }
            zip.finish()
            zip.flush()
            Outcome.Ok(BackupSummary(fileName(), manifest, bookCount, counter.count))
        } catch (e: java.io.IOException) {
            Outcome.Failed(Message("backup.restore_failed"))
        }
    }

    /** Reads the whole stream; changes nothing. */
    fun check(input: InputStream): BackupCheck =
        try {
            BackupCheck.Valid(scan(input, null).manifest)
        } catch (e: NotLeggio) {
            BackupCheck.NotLeggio
        } catch (e: TooNew) {
            BackupCheck.TooNew(e.formatVersion)
        }

    /** Failed outcomes carry `backup.not_leggio`, `backup.newer_version` or `backup.restore_failed`. */
    fun restore(input: InputStream): Outcome<RestoreSummary> {
        var session: RestoreSession? = null
        return try {
            val scanned =
                scan(input) {
                    store.beginRestore().also { session = it }
                }
            checkNotNull(session).commit(scanned.databaseJson)
            Outcome.Ok(RestoreSummary(scanned.manifest, scanned.bookCount))
        } catch (e: NotLeggio) {
            abort(session)
            Outcome.Failed(Message("backup.not_leggio"))
        } catch (e: TooNew) {
            abort(session)
            Outcome.Failed(Message("backup.newer_version"))
        } catch (e: java.io.IOException) {
            abort(session)
            Outcome.Failed(Message("backup.restore_failed"))
        } catch (e: RuntimeException) {
            abort(session)
            Outcome.Failed(Message("backup.restore_failed"))
        }
    }

    private fun abort(session: RestoreSession?) {
        runCatching { session?.abort() }
    }

    private class NotLeggio : RuntimeException()

    private class TooNew(
        val formatVersion: Int,
    ) : RuntimeException()

    private class Scanned(
        val manifest: BackupManifest,
        val databaseJson: String,
        val bookCount: Int,
    )

    /** One pass over the zip. [begin] is called once, after the manifest was accepted, to get the staging area. */
    private fun scan(
        input: InputStream,
        begin: (() -> RestoreSession)?,
    ): Scanned {
        val zip = ZipInputStream(input)
        try {
            val first = zip.nextEntry ?: throw NotLeggio()
            if (first.name != BackupEntries.MANIFEST) throw NotLeggio()
            val manifest = parseManifest(readBounded(zip, MAX_MANIFEST_BYTES).toString(Charsets.UTF_8))
            if (manifest.formatVersion > BACKUP_FORMAT_VERSION) throw TooNew(manifest.formatVersion)
            val session = begin?.invoke()
            var database: String? = null
            var books = 0
            var entry = zip.nextEntry
            var entries = 0
            val budget = Budget(MAX_TOTAL_BYTES)
            while (entry != null) {
                if (++entries > MAX_ENTRIES) throw NotLeggio()
                val name = entry.name
                when {
                    entry.isDirectory -> Unit
                    name == BackupEntries.DATABASE -> {
                        val bytes = readBounded(zip, MAX_DATABASE_BYTES)
                        budget.spend(bytes.size.toLong())
                        database = bytes.toString(Charsets.UTF_8)
                    }
                    isStoredFile(name) -> {
                        if (name.startsWith(BackupEntries.BOOKS_DIR)) books++
                        session?.putFile(name, NonClosing(zip, budget))
                    }
                    else -> throw NotLeggio()
                }
                entry = zip.nextEntry
            }
            val db = database?.takeIf { it.isNotBlank() } ?: throw NotLeggio()
            runCatching { Json.parseToJsonElement(db).jsonObject["tables"]!!.jsonObject }.getOrNull() ?: throw NotLeggio()
            return Scanned(manifest, db, books)
        } catch (e: java.util.zip.ZipException) {
            throw NotLeggio()
        }
    }

    private fun parseManifest(text: String): BackupManifest {
        val json: JsonObject = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw NotLeggio()
        return runCatching {
            BackupManifest(
                json.getValue("formatVersion").jsonPrimitive.int,
                json.getValue("appVersion").jsonPrimitive.content,
                json.getValue("createdAt").jsonPrimitive.long,
            )
        }.getOrNull()?.takeIf { it.formatVersion >= 1 } ?: throw NotLeggio()
    }

    private fun manifestJson(manifest: BackupManifest): String =
        buildJsonObject {
            put("formatVersion", manifest.formatVersion)
            put("appVersion", manifest.appVersion)
            put("createdAt", manifest.createdAt)
        }.toString()

    /** `books/<name>` or `covers/<name>` with a plain file name (no `..`, no separators, no absolute path). */
    private fun isStoredFile(name: String): Boolean {
        val dir =
            listOf(BackupEntries.BOOKS_DIR, BackupEntries.COVERS_DIR).firstOrNull { name.startsWith(it) } ?: return false
        val rest = name.removePrefix(dir)
        return rest.isNotEmpty() && rest != "." && rest != ".." && '/' !in rest && '\\' !in rest && '\u0000' !in rest
    }

    /** Reads at most [max] bytes of the current entry; a bigger entry is not a valid backup (zip bomb guard). */
    private fun readBounded(
        zip: InputStream,
        max: Int,
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = zip.read(buffer)
            if (n < 0) break
            if (out.size() + n > max) throw NotLeggio()
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** Total uncompressed bytes allowed for one restore. */
    private class Budget(
        private var left: Long,
    ) {
        fun spend(n: Long) {
            left -= n
            if (left < 0) throw NotLeggio()
        }
    }

    /** Lets the store read one entry without closing the whole zip. */
    private class NonClosing(
        private val zip: ZipInputStream,
        private val budget: Budget,
    ) : InputStream() {
        override fun read(): Int = zip.read().also { if (it >= 0) budget.spend(1) }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int = zip.read(b, off, len).also { if (it > 0) budget.spend(it.toLong()) }

        override fun close() = Unit
    }

    private class CountingOutputStream(
        out: OutputStream,
    ) : FilterOutputStream(out) {
        var count = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(
            b: ByteArray,
            off: Int,
            len: Int,
        ) {
            out.write(b, off, len)
            count += len
        }
    }

    /**
     * The reminder to show when Leggio is opened, or null. Reference time = `backup.last_at`, or the owner profile's
     * `createdAt` when there never was a backup. Days = whole days (24 h) between the reference and now. Shown when
     * `backup.reminder_days` > 0 and days >= it. 0 = reminder off. Message `backup.reminder` with `{days}`.
     */
    fun reminder(): BackupReminder? {
        val limit = serverSettings.get().backupReminderDays
        if (limit <= 0) return null
        val reference =
            settings.get(SettingKeys.BACKUP_LAST_AT)?.toLongOrNull()
                ?: profiles.get(OWNER_PROFILE_ID)?.createdAt
                ?: return null
        val days = ((clock.now() - reference) / DAY_MS).toInt()
        if (days < limit) return null
        return BackupReminder(days, Message("backup.reminder", mapOf("days" to days.toString())))
    }

    private companion object {
        const val DAY_MS = 86_400_000L
        const val MAX_MANIFEST_BYTES = 64 * 1024
        const val MAX_DATABASE_BYTES = 256 * 1024 * 1024
        const val MAX_ENTRIES = 200_000
        const val MAX_TOTAL_BYTES = 64L * 1024 * 1024 * 1024
    }
}

/** What the explanation / warning screen of US-5.05 shows next. */
sealed interface BatteryPrompt {
    /** Nothing: already excluded. */
    data object None : BatteryPrompt

    /** First start: explain why, with a button that opens the system request. */
    data object Explain : BatteryPrompt

    /** Refused earlier: the warning "Battery optimisation is on: ..." with a link to the system settings. */
    data object Warn : BatteryPrompt
}

/**
 * US-5.05. On every server start the UI asks [promptForServerStart]:
 * excluded already -> None; the explanation never answered -> Explain; otherwise (explained, still optimised) -> Warn.
 * [explanationAccepted] is the explanation's button: sets `battery.explained` = "1" and opens the system request.
 */
class BatteryOptimisationService(
    private val advisor: BatteryOptimisationAdvisor,
    private val settings: SettingRepository,
) {
    fun promptForServerStart(): BatteryPrompt =
        when {
            advisor.isIgnoringOptimisations() -> BatteryPrompt.None
            settings.get(SettingKeys.BATTERY_EXPLAINED) != "1" -> BatteryPrompt.Explain
            else -> BatteryPrompt.Warn
        }

    fun explanationAccepted() {
        settings.put(SettingKeys.BATTERY_EXPLAINED, "1")
        advisor.openSystemRequest()
    }

    fun openSystemSettings() = advisor.openSystemSettings()
}

/**
 * US-5.06 "Every text has both languages". Compares English and Italian catalogues; the domain step calls [runAll]
 * with the repository root and expects every report `ok`. A blank Italian value counts as missing.
 * Placeholders: `{name}` (core messages, web) and `%1$s` / `%d` (Android) must match between the two languages.
 * The same rules are checked in CI by `npm run check:i18n` (web) and `scripts/check-android-strings.py` (app).
 */
object LocaleCatalogCheck {
    private val BRACES = Regex("\\{[A-Za-z0-9_]+}")
    private val PERCENT = Regex("%(?:\\d+\\$)?[sdf]")

    fun compare(
        catalog: String,
        english: Map<String, String>,
        italian: Map<String, String>,
    ): CatalogReport = compare(catalog, english, italian, BRACES)

    private fun compare(
        catalog: String,
        english: Map<String, String>,
        italian: Map<String, String>,
        placeholder: Regex,
    ): CatalogReport {
        fun placeholders(text: String) =
            placeholder
                .findAll(text)
                .map { it.value }
                .sorted()
                .toList()
        return CatalogReport(
            catalog = catalog,
            missingInItalian = english.keys.filter { italian[it].isNullOrBlank() },
            missingInEnglish = italian.keys.filter { it !in english },
            placeholderMismatch =
                english.keys.filter { key ->
                    val it = italian[key]
                    !it.isNullOrBlank() && placeholders(english.getValue(key)) != placeholders(it)
                },
        )
    }

    /** `messages/en.properties` against `messages/it.properties` (classpath). */
    fun coreMessages(): CatalogReport {
        fun load(language: String): Map<String, String> {
            val stream = LocaleCatalogCheck::class.java.getResourceAsStream("/messages/$language.properties") ?: return emptyMap()
            val props = Properties()
            stream.use { props.load(it.reader(Charsets.UTF_8)) }
            return props.stringPropertyNames().associateWith { props.getProperty(it) }
        }
        return compare("core messages", load("en"), load("it"))
    }

    /** The `strings` files of `res/values` against those of `res/values-it` (strings and plurals; `translatable="false"` skipped). */
    fun androidStrings(resDir: File): CatalogReport {
        fun load(folder: File): Map<String, String> {
            val out = linkedMapOf<String, String>()
            folder
                .listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }
                .orEmpty()
                .sortedBy { it.name }
                .forEach { file ->
                    val root =
                        DocumentBuilderFactory
                            .newInstance()
                            .newDocumentBuilder()
                            .parse(file)
                            .documentElement
                    val nodes = root.childNodes
                    for (i in 0 until nodes.length) {
                        val node = nodes.item(i) as? org.w3c.dom.Element ?: continue
                        if (node.getAttribute("translatable") == "false") continue
                        val name = node.getAttribute("name")
                        when (node.tagName) {
                            "string" -> out[name] = node.textContent.trim()
                            "plurals" -> {
                                val items = node.getElementsByTagName("item")
                                for (j in 0 until items.length) {
                                    val item = items.item(j) as org.w3c.dom.Element
                                    out["$name#${item.getAttribute("quantity")}"] = item.textContent.trim()
                                }
                            }
                        }
                    }
                }
            return out
        }
        val english = load(File(resDir, "values"))
        val italian = load(File(resDir, "values-it"))
        // Italian only needs the quantities `one` and `other`; other English quantities are not required.
        val required = english.filterKeys { !it.contains('#') || it.substringAfter('#') in setOf("one", "other") }
        val report = compare("android strings", required, italian, PERCENT)
        return report.copy(missingInEnglish = italian.keys.filter { it !in english })
    }

    /** `web/reader/src/i18n` and `web/library/src/i18n`: `en.json` against `it.json`. */
    fun webCatalogs(webDir: File): List<CatalogReport> =
        listOf("reader", "library").map { name ->
            fun load(language: String): Map<String, String> {
                val file = File(webDir, "$name/src/i18n/$language.json")
                if (!file.exists()) return emptyMap()
                return Json
                    .parseToJsonElement(file.readText(Charsets.UTF_8))
                    .jsonObject
                    .mapValues { it.value.jsonPrimitive.content }
            }
            compare("web $name", load("en"), load("it"))
        }

    /** Core, Android and both web catalogues. [repoRoot] is the repository folder (the one with `DESIGN.md`). */
    fun runAll(repoRoot: File): List<CatalogReport> =
        listOf(coreMessages(), androidStrings(File(repoRoot, "android/app/src/main/res"))) + webCatalogs(File(repoRoot, "web"))
}
