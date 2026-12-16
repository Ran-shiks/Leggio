package app.leggio.server.testing

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Profile
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Role
import app.leggio.core.model.Shelf
import app.leggio.core.port.BackupStore
import app.leggio.core.port.RestoreSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * In-memory [BackupStore] over the fakes of one [TestRepositories] (books, covers in `repos.files`, every table
 * the real database holds). `exportDatabase()` writes the same `database.json` shape as the Room implementation
 * (the design notes, same table and column names as `RoomBackupStore`); `beginRestore().commit` replaces every
 * table and file of that `TestRepositories`. Ephemeral stores (sessions, approvals) are not part of it.
 */
class InMemoryBackupStore(
    private val repos: TestRepositories,
) : BackupStore {
    override fun exportDatabase(): String =
        buildJsonObject {
            put("schema", JsonPrimitive(SCHEMA))
            put(
                "tables",
                buildJsonObject {
                    put("profile", rows(repos.profiles.list()) { profileRow(it) })
                    put("device", rows(repos.devices.list()) { deviceRow(it) })
                    put("book", rows(repos.books.list()) { bookRow(it) })
                    put("shelf", rows(repos.shelves.list()) { shelfRow(it) })
                    put("book_shelf", rows(repos.shelves.allLinks()) { row("book_id" to it.first, "shelf_id" to it.second) })
                    put(
                        "guest_shelf_access",
                        rows(repos.guestStore.shelfAccessRows()) { row("profile_id" to it.first, "shelf_id" to it.second) },
                    )
                    put("reading_state", rows(repos.states.all()) { stateRow(it) })
                    put("annotation", rows(repos.annotations.all()) { annotationRow(it) })
                    put(
                        "color_label",
                        rows(
                            repos.colorLabels
                                .all()
                                .entries
                                .toList(),
                        ) {
                            row(
                                "profile_id" to it.key.first,
                                "color" to it.key.second,
                                "name" to it.value,
                            )
                        },
                    )
                    put(
                        "owner_overlay",
                        rows(repos.guestStore.overlayRows()) { row("book_id" to it.first, "guest_profile_id" to it.second) },
                    )
                    put(
                        "setting",
                        rows(
                            repos.settings
                                .all()
                                .entries
                                .toList(),
                        ) { row("key" to it.key, "value" to it.value) },
                    )
                },
            )
        }.toString()

    override fun listFiles(): List<String> = repos.files.paths().sorted()

    override fun openFile(relativePath: String): InputStream = ByteArrayInputStream(repos.files.bytes(relativePath))

    override fun beginRestore(): RestoreSession {
        val staged = linkedMapOf<String, ByteArray>()
        return object : RestoreSession {
            override fun putFile(
                relativePath: String,
                content: InputStream,
            ) {
                require(isSafe(relativePath)) { "bad path $relativePath" }
                staged[relativePath] = content.readBytes()
            }

            override fun commit(databaseJson: String) {
                // Everything is parsed before anything is replaced: a bad file changes nothing.
                val tables =
                    Json
                        .parseToJsonElement(databaseJson)
                        .jsonObject
                        .getValue("tables")
                        .jsonObject

                fun table(name: String): List<JsonObject> = tables[name]?.jsonArray?.map { it.jsonObject }.orEmpty()
                val profiles = table("profile").map { it.toProfile() }
                val devices = table("device").map { it.toDevice() }
                val books = table("book").map { it.toBook() }
                val shelves = table("shelf").map { Shelf(it.str("id"), it.str("name"), it.int("sort_order"), it.long("created_at")) }
                val links = table("book_shelf").map { it.str("book_id") to it.str("shelf_id") }
                val access = table("guest_shelf_access").map { it.str("profile_id") to it.str("shelf_id") }
                val states = table("reading_state").map { it.toState() }
                val annotations = table("annotation").map { it.toAnnotation() }
                val labels = table("color_label").associate { (it.str("profile_id") to it.int("color")) to it.str("name") }
                val overlays = table("owner_overlay").map { it.str("book_id") to it.str("guest_profile_id") }
                val settings = table("setting").associate { it.str("key") to it.str("value") }

                repos.profiles.replaceAll(profiles)
                repos.devices.replaceAll(devices)
                repos.books.replaceAll(books)
                repos.shelves.replaceAll(shelves, links)
                repos.guestStore.replaceAll(access, overlays)
                repos.states.replaceAll(states)
                repos.annotations.replaceAll(annotations)
                repos.colorLabels.replaceAll(labels)
                repos.settings.replaceAll(settings)
                repos.files.replaceAll(staged.toMap())
            }

            override fun abort() = staged.clear()
        }
    }

    private fun isSafe(path: String): Boolean {
        val dir = listOf("books/", "covers/").firstOrNull { path.startsWith(it) } ?: return false
        val name = path.removePrefix(dir)
        return name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name
    }

    private fun <T> rows(
        items: List<T>,
        build: (T) -> JsonObject,
    ) = JsonArray(items.map(build))

    private fun row(vararg pairs: Pair<String, Any?>): JsonObject =
        buildJsonObject {
            pairs.forEach { (k, v) ->
                put(
                    k,
                    when (v) {
                        null -> JsonNull
                        is Boolean -> JsonPrimitive(if (v) 1 else 0)
                        is Number -> JsonPrimitive(v)
                        else -> JsonPrimitive(v.toString())
                    },
                )
            }
        }

    private fun profileRow(p: Profile) =
        row(
            "id" to p.id,
            "name" to p.name,
            "role" to p.role.name.lowercase(),
            "can_download" to p.canDownload,
            "can_upload" to p.canUpload,
            "created_at" to p.createdAt,
        )

    private fun deviceRow(d: Device) =
        row(
            "id" to d.id,
            "profile_id" to d.profileId,
            "label" to d.label,
            "secret_hash" to d.secretHash,
            "status" to d.status.name.lowercase(),
            "settings_json" to d.settingsJson,
            "created_at" to d.createdAt,
            "approved_at" to d.approvedAt,
            "last_seen_at" to d.lastSeenAt,
        )

    private fun bookRow(b: Book) =
        row(
            "id" to b.id,
            "sha256" to b.sha256,
            "format" to b.format.name.lowercase(),
            "title" to b.title,
            "author" to b.author,
            "cover_path" to b.coverPath,
            "file_path" to b.filePath,
            "size_bytes" to b.sizeBytes,
            "has_text" to b.hasText,
            "source" to b.source.name.lowercase(),
            "added_by_profile_id" to b.addedByProfileId,
            "added_at" to b.addedAt,
        )

    private fun shelfRow(s: Shelf) = row("id" to s.id, "name" to s.name, "sort_order" to s.sortOrder, "created_at" to s.createdAt)

    private fun stateRow(s: ReadingState) =
        row(
            "profile_id" to s.profileId,
            "book_id" to s.bookId,
            "locator_json" to s.locatorJson,
            "progression" to s.progression,
            "status" to s.status.name.lowercase(),
            "last_opened_at" to s.lastOpenedAt,
            "updated_at" to s.updatedAt,
            "updated_by_device_id" to s.updatedByDeviceId,
        )

    private fun annotationRow(a: Annotation) =
        row(
            "id" to a.id,
            "book_id" to a.bookId,
            "profile_id" to a.profileId,
            "kind" to a.kind.name.lowercase(),
            "color" to a.color,
            "locator_json" to a.locatorJson,
            "quote" to a.quote,
            "note" to a.note,
            "created_at" to a.createdAt,
            "updated_at" to a.updatedAt,
            "deleted_at" to a.deletedAt,
            "updated_by_device_id" to a.updatedByDeviceId,
        )

    private fun JsonObject.prim(name: String): JsonPrimitive? = (this[name] as? JsonPrimitive)?.takeUnless { it is JsonNull }

    private fun JsonObject.str(name: String): String = prim(name)?.contentOrNull ?: error("missing $name")

    private fun JsonObject.strOrNull(name: String): String? = prim(name)?.contentOrNull

    private fun JsonObject.long(name: String): Long = prim(name)?.longOrNull ?: error("missing $name")

    private fun JsonObject.longOrNull(name: String): Long? = prim(name)?.longOrNull

    private fun JsonObject.int(name: String): Int = long(name).toInt()

    private fun JsonObject.flag(name: String): Boolean =
        prim(name)?.let { it.booleanOrNull ?: (it.longOrNull == 1L) } ?: error("missing $name")

    private fun JsonObject.toProfile() =
        Profile(str("id"), str("name"), Role.valueOf(str("role").uppercase()), flag("can_download"), flag("can_upload"), long("created_at"))

    private fun JsonObject.toDevice() =
        Device(
            str("id"),
            str("profile_id"),
            str("label"),
            strOrNull("secret_hash"),
            DeviceStatus.valueOf(str("status").uppercase()),
            strOrNull("settings_json"),
            long("created_at"),
            longOrNull("approved_at"),
            longOrNull("last_seen_at"),
        )

    private fun JsonObject.toBook() =
        Book(
            str("id"),
            str("sha256"),
            BookFormat.valueOf(str("format").uppercase()),
            str("title"),
            str("author"),
            strOrNull("cover_path"),
            str("file_path"),
            long("size_bytes"),
            prim("has_text")?.let { it.booleanOrNull ?: (it.longOrNull == 1L) },
            BookSource.valueOf(str("source").uppercase()),
            str("added_by_profile_id"),
            long("added_at"),
        )

    private fun JsonObject.toState() =
        ReadingState(
            str("profile_id"),
            str("book_id"),
            strOrNull("locator_json"),
            prim("progression")?.doubleOrNull ?: error("missing progression"),
            ReadingStatus.valueOf(str("status").uppercase()),
            longOrNull("last_opened_at"),
            long("updated_at"),
            str("updated_by_device_id"),
        )

    private fun JsonObject.toAnnotation() =
        Annotation(
            str("id"),
            str("book_id"),
            str("profile_id"),
            AnnotationKind.valueOf(str("kind").uppercase()),
            longOrNull("color")?.toInt(),
            str("locator_json"),
            strOrNull("quote"),
            strOrNull("note"),
            long("created_at"),
            long("updated_at"),
            longOrNull("deleted_at"),
            str("updated_by_device_id"),
        )

    private companion object {
        const val SCHEMA = 1
    }
}
