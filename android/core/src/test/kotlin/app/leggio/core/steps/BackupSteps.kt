package app.leggio.core.steps

import app.leggio.core.MessageCatalog
import app.leggio.core.model.BackupCheck
import app.leggio.core.model.BackupReminder
import app.leggio.core.model.BackupSummary
import app.leggio.core.model.Outcome
import app.leggio.core.model.Profile
import app.leggio.core.model.RestoreSummary
import app.leggio.core.model.Role
import app.leggio.core.model.ServerSettings
import app.leggio.core.service.BackupService
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.support.FakeBackupStore
import app.leggio.core.support.FakeClock
import app.leggio.core.support.FakeProfileRepository
import app.leggio.core.support.FakeServerSettings
import app.leggio.core.support.RecordingSettings
import app.leggio.core.support.World
import app.leggio.core.support.unzip
import app.leggio.core.support.zipOf
import io.cucumber.java.Before
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import java.time.LocalDate
import java.time.ZoneOffset

/** US-5.04 (domain): the backup file, restoring on another phone, refusing other files, the reminder. */
class BackupSteps {
    /** One phone: its storage, settings and backup service. */
    private class Phone(
        clock: FakeClock,
    ) {
        val settings = RecordingSettings()
        val store = FakeBackupStore(settings)
        val serverSettings = FakeServerSettings()
        val profiles = FakeProfileRepository()
        val service = BackupService(store, settings, serverSettings, profiles, { "1.0.0" }, clock)

        init {
            profiles.insert(Profile(OWNER_PROFILE_ID, "Io", Role.OWNER, canDownload = true, canUpload = true, createdAt = clock.now()))
        }
    }

    private val dayMs = 86_400_000L
    private lateinit var clock: FakeClock
    private lateinit var phone: Phone
    private lateinit var newPhone: Phone
    private val catalog = MessageCatalog.load("en")

    private var created: Pair<ByteArray, BackupSummary>? = null
    private var restored: Outcome<RestoreSummary>? = null
    private var refused: List<Outcome<RestoreSummary>> = emptyList()
    private var refusedFile: ByteArray = ByteArray(0)
    private var before: Any? = null
    private var reminder: BackupReminder? = null

    @Before
    fun freshBackupDomain() {
        clock =
            FakeClock(
                LocalDate
                    .parse("2026-12-14")
                    .atStartOfDay()
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli() + 10 * 3_600_000L,
            )
        phone = Phone(clock)
        newPhone = Phone(clock)
        created = null
        restored = null
        refused = emptyList()
        before = null
        reminder = null
    }

    private fun row(vararg pairs: Pair<String, Any?>): JsonObject =
        buildJsonObject {
            pairs.forEach { (k, v) ->
                when (v) {
                    null -> put(k, kotlinx.serialization.json.JsonNull)
                    is Number -> put(k, v)
                    else -> put(k, v.toString())
                }
            }
        }

    /** 3 books with files and covers, 2 shelves, 1 guest with a device, annotations (one deleted), positions, colour names. */
    private fun seedLibrary(p: Phone) {
        val t = clock.now()
        (1..3).forEach { n ->
            p.store.files["books/b$n.epub"] = "book $n content".toByteArray()
            p.store.files["covers/b$n.jpg"] = "cover $n".toByteArray()
        }
        p.store.tables["profile"] =
            listOf(
                row("id" to OWNER_PROFILE_ID, "name" to "Io", "role" to "owner", "can_download" to 1, "can_upload" to 1, "created_at" to 1),
                row("id" to "guest-marco", "name" to "Marco", "role" to "guest", "can_download" to 1, "can_upload" to 0, "created_at" to t),
            )
        p.store.tables["device"] =
            listOf(
                row(
                    "id" to "dev-pc",
                    "profile_id" to OWNER_PROFILE_ID,
                    "label" to "Office PC",
                    "secret_hash" to "hash-pc",
                    "status" to "approved",
                    "created_at" to t,
                ),
                row(
                    "id" to "dev-marco",
                    "profile_id" to "guest-marco",
                    "label" to "Marco's laptop",
                    "secret_hash" to "hash-marco",
                    "status" to "approved",
                    "created_at" to t,
                ),
            )
        p.store.tables["book"] =
            (1..3).map { n ->
                row("id" to "b$n", "title" to "Book $n", "file_path" to "books/b$n.epub", "cover_path" to "covers/b$n.jpg", "added_at" to t)
            }
        p.store.tables["shelf"] =
            listOf(row("id" to "s1", "name" to "Classics", "sort_order" to 0), row("id" to "s2", "name" to "Travel", "sort_order" to 1))
        p.store.tables["book_shelf"] = listOf(row("book_id" to "b1", "shelf_id" to "s1"), row("book_id" to "b2", "shelf_id" to "s2"))
        p.store.tables["guest_shelf_access"] = listOf(row("profile_id" to "guest-marco", "shelf_id" to "s1"))
        p.store.tables["reading_state"] =
            listOf(
                row("profile_id" to OWNER_PROFILE_ID, "book_id" to "b1", "progression" to 0.45, "status" to "reading", "updated_at" to t),
                row("profile_id" to "guest-marco", "book_id" to "b1", "progression" to 0.1, "status" to "reading", "updated_at" to t),
            )
        p.store.tables["annotation"] =
            listOf(
                row(
                    "id" to "a1",
                    "book_id" to "b1",
                    "profile_id" to OWNER_PROFILE_ID,
                    "color" to 2,
                    "note" to "remember",
                    "updated_at" to t,
                    "deleted_at" to null,
                ),
                row(
                    "id" to "a2",
                    "book_id" to "b1",
                    "profile_id" to OWNER_PROFILE_ID,
                    "color" to 1,
                    "note" to null,
                    "updated_at" to t,
                    "deleted_at" to t,
                ),
                row(
                    "id" to "a3",
                    "book_id" to "b1",
                    "profile_id" to "guest-marco",
                    "color" to 3,
                    "note" to "guest note",
                    "updated_at" to t,
                    "deleted_at" to null,
                ),
            )
        p.store.tables["color_label"] = listOf(row("profile_id" to OWNER_PROFILE_ID, "color" to 2, "name" to "Important"))
        p.store.tables["owner_overlay"] = listOf(row("book_id" to "b1", "guest_id" to "guest-marco"))
        p.settings.put("battery.explained", "1")
        p.settings.put("server.idle_timeout_min", "45")
    }

    private fun bookCount(json: JsonObject): Int = json["tables"]!!.jsonObject["book"]!!.jsonArray.size

    // ---- the backup contains everything ----

    @Given("the library has {int} books, {int} shelves, {int} guest and annotations")
    fun libraryWithData(
        books: Int,
        shelves: Int,
        guests: Int,
    ) {
        seedLibrary(phone)
        assertEquals(books, phone.store.tables["book"]!!.size)
        assertEquals(shelves, phone.store.tables["shelf"]!!.size)
        assertEquals(guests, phone.store.tables["profile"]!!.count { it["role"]!!.jsonPrimitive.content == "guest" })
    }

    @When("I create a backup")
    fun iCreateABackup() {
        val out = java.io.ByteArrayOutputStream()
        val outcome = phone.service.create(out)
        assertTrue(outcome is Outcome.Ok, "create failed: $outcome")
        created = out.toByteArray() to (outcome as Outcome.Ok).value
    }

    @Then("I get one .zip file named like {string}")
    fun oneZipNamedLike(name: String) {
        val (bytes, summary) = checkNotNull(created)
        assertEquals(name, phone.service.fileName())
        assertEquals(name, summary.fileName)
        assertTrue(bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte(), "not a zip")
        assertEquals(bytes.size.toLong(), summary.sizeBytes)
        assertEquals(3, summary.bookCount)
    }

    @Then("it contains the book files, covers, positions, annotations, colour names, shelves, profiles, devices and settings")
    fun itContainsEverything() {
        val entries = unzip(checkNotNull(created).first)
        val names = entries.map { it.first }
        assertEquals("manifest.json", names.first(), "manifest.json must be the first entry")
        assertTrue("database.json" in names, names.toString())
        val manifest = Json.parseToJsonElement(String(entries.first().second)).jsonObject
        assertEquals(1, manifest["formatVersion"]!!.jsonPrimitive.int)
        assertEquals("1.0.0", manifest["appVersion"]!!.jsonPrimitive.content)
        assertEquals(clock.now(), manifest["createdAt"]!!.jsonPrimitive.long)
        (1..3).forEach { n ->
            assertEquals("book $n content", String(entries.first { it.first == "books/b$n.epub" }.second))
            assertEquals("cover $n", String(entries.first { it.first == "covers/b$n.jpg" }.second))
        }
        assertEquals(names.size, names.toSet().size, "duplicate entries")

        val database = Json.parseToJsonElement(String(entries.first { it.first == "database.json" }.second)).jsonObject
        val tables = database["tables"]!!.jsonObject
        val expectedRows =
            mapOf(
                "book" to 3,
                "shelf" to 2,
                "book_shelf" to 2,
                "profile" to 2,
                "device" to 2,
                "guest_shelf_access" to 1,
                "reading_state" to 2,
                "annotation" to 3,
                "color_label" to 1,
                "owner_overlay" to 1,
            )
        expectedRows.forEach { (table, count) -> assertEquals(count, tables[table]!!.jsonArray.size, "rows of $table") }
        assertTrue(
            tables["annotation"]!!.jsonArray.any {
                it.jsonObject["deleted_at"]!!.jsonPrimitive.content != "null"
            },
            "deleted annotation missing",
        )
        assertTrue(
            tables["device"]!!.jsonArray.all {
                it.jsonObject["secret_hash"]!!
                    .jsonPrimitive.content
                    .startsWith("hash-")
            },
        )
        val settings =
            tables["setting"]!!.jsonArray.associate {
                it.jsonObject["key"]!!.jsonPrimitive.content to
                    it.jsonObject["value"]!!.jsonPrimitive.content
            }
        assertEquals("1", settings["battery.explained"])
        assertEquals("45", settings["server.idle_timeout_min"])
        assertEquals(clock.now().toString(), settings["backup.last_at"], "the backup must say it is the last one")
    }

    // ---- restore on another phone ----

    @Given("a backup made on the old phone")
    fun backupMadeOnOldPhone() {
        seedLibrary(phone)
        iCreateABackup()
    }

    @When("I restore it on a new phone with an empty Leggio")
    fun restoreOnNewPhone() {
        assertTrue(newPhone.store.tables.isEmpty() && newPhone.store.files.isEmpty())
        restored = newPhone.service.restore(java.io.ByteArrayInputStream(checkNotNull(created).first))
    }

    @Then("the library, shelves, annotations and positions are the same as on the old phone")
    fun sameAsOldPhone() {
        val outcome = checkNotNull(restored)
        assertTrue(outcome is Outcome.Ok, "restore failed: $outcome")
        assertEquals(3, (outcome as Outcome.Ok).value.bookCount)
        assertEquals(1, newPhone.store.commits)
        assertEquals(phone.store.snapshot(), newPhone.store.snapshot())
        assertEquals(3, bookCount(newPhone.store.snapshot().first))
        assertEquals(phone.store.files.keys, newPhone.store.files.keys)
    }

    @Then("approved browsers must enter with the code but need no new approval")
    fun approvedStayApproved() {
        val devices = newPhone.store.tables["device"]!!
        assertEquals(phone.store.tables["device"], devices)
        devices.forEach {
            assertEquals("approved", it["status"]!!.jsonPrimitive.content)
            assertNotNull(it["secret_hash"]!!.jsonPrimitive.content)
        }
        val tables =
            newPhone.store
                .snapshot()
                .first["tables"]!!
                .jsonObject.keys
        assertTrue(tables.none { it.contains("session") || it.contains("approval") }, "ephemeral tables must not be restored: $tables")
    }

    // ---- not a Leggio backup ----

    @When("I restore {string}")
    fun iRestoreFile(name: String) {
        assertEquals("holiday-photos.zip", name)
        seedLibrary(phone)
        before = phone.store.snapshot()
        refusedFile =
            zipOf("IMG_0001.jpg" to "jpeg".toByteArray(), "IMG_0002.jpg" to "jpeg".toByteArray(), "notes/readme.txt" to "hi".toByteArray())
        val manifest = """{"formatVersion":1,"appVersion":"1.0.0","createdAt":1}""".toByteArray()
        val otherNotLeggio =
            listOf(
                refusedFile,
                "just some text, not a zip".toByteArray(),
                zipOf("manifest.json" to manifest, "books/b1.epub" to "x".toByteArray()),
                zipOf(
                    "manifest.json" to manifest,
                    "database.json" to """{"schema":1,"tables":{}}""".toByteArray(),
                    "../evil.txt" to "x".toByteArray(),
                ),
            )
        refused = otherNotLeggio.map { phone.service.restore(java.io.ByteArrayInputStream(it)) }
        val first = refused.first()
        World.messages = listOfNotNull((first as? Outcome.Failed)?.message)
    }

    @Then("nothing changes")
    fun nothingChanges() {
        refused.forEachIndexed { i, outcome ->
            assertTrue(outcome is Outcome.Failed, "file #$i was accepted: $outcome")
            assertEquals("backup.not_leggio", (outcome as Outcome.Failed).message.key, "file #$i")
        }
        assertEquals("This file is not a Leggio backup", catalog.format(World.messages.single()))
        assertEquals(before, phone.store.snapshot())
        assertEquals(0, phone.store.commits, "nothing may be committed")
        assertEquals(BackupCheck.NotLeggio, phone.service.check(java.io.ByteArrayInputStream(refusedFile)))
    }

    // ---- reminder ----

    @Given("the backup reminder is set to {int} days")
    fun reminderSetTo(days: Int) {
        phone.serverSettings.put(ServerSettings(backupReminderDays = days))
    }

    @Given("the backup reminder is off")
    fun reminderOff() {
        phone.serverSettings.put(ServerSettings(backupReminderDays = 0))
    }

    @Given("the last backup was {int} days ago")
    fun lastBackupDaysAgo(days: Int) {
        phone.settings.put("backup.last_at", (clock.now() - days * dayMs).toString())
    }

    @When("I open Leggio")
    fun iOpenLeggio() {
        reminder = phone.service.reminder()
    }

    @Then("no reminder is shown")
    fun noReminder() {
        assertNull(reminder, "unexpected reminder: $reminder")
    }

    @Then("I see {string}")
    fun iSeeReminder(text: String) {
        val shown = checkNotNull(reminder) { "no reminder was shown" }
        assertEquals("backup.reminder", shown.message.key)
        assertEquals(text, catalog.format(shown.message))
    }
}
