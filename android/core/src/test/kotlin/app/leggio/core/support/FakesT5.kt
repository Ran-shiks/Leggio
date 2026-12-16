package app.leggio.core.support

import app.leggio.core.port.BackupStore
import app.leggio.core.port.RestoreSession
import app.leggio.core.port.SettingRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Settings that can be listed and replaced, so the fake backup store can export and restore them. */
class RecordingSettings : SettingRepository {
    private val rows = linkedMapOf<String, String>()

    override fun get(key: String): String? = rows[key]

    override fun put(
        key: String,
        value: String,
    ) {
        rows[key] = value
    }

    fun all(): Map<String, String> = rows.toMap()

    fun replaceAll(newRows: Map<String, String>) {
        rows.clear()
        rows.putAll(newRows)
    }
}

/**
 * One phone's storage behind [BackupStore]: tables as JSON rows (the `setting` table is the live [settings]) and files by
 * relative path. Writes the `database.json` shape of the design notes. [commits] and [aborts] count the restore calls.
 */
class FakeBackupStore(
    private val settings: RecordingSettings,
) : BackupStore {
    val tables = linkedMapOf<String, List<JsonObject>>()
    val files = linkedMapOf<String, ByteArray>()
    var commits = 0
        private set
    var aborts = 0
        private set

    override fun exportDatabase(): String =
        buildJsonObject {
            put("schema", 1)
            put(
                "tables",
                buildJsonObject {
                    tables.forEach { (name, rows) -> put(name, JsonArray(rows)) }
                    put(
                        "setting",
                        JsonArray(
                            settings.all().map { (k, v) ->
                                buildJsonObject {
                                    put("key", k)
                                    put("value", v)
                                }
                            },
                        ),
                    )
                },
            )
        }.toString()

    override fun listFiles(): List<String> = files.keys.toList()

    override fun openFile(relativePath: String): InputStream = ByteArrayInputStream(files.getValue(relativePath))

    override fun beginRestore(): RestoreSession {
        val staged = linkedMapOf<String, ByteArray>()
        return object : RestoreSession {
            override fun putFile(
                relativePath: String,
                content: InputStream,
            ) {
                staged[relativePath] = content.readBytes()
            }

            override fun commit(databaseJson: String) {
                val parsed = Json.parseToJsonElement(databaseJson).jsonObject["tables"]!!.jsonObject
                tables.clear()
                parsed.forEach { (name, rows) ->
                    if (name != "setting") tables[name] = rows.jsonArray.map { it.jsonObject }
                }
                settings.replaceAll(
                    parsed["setting"]
                        ?.jsonArray
                        ?.associate {
                            it.jsonObject["key"]!!.jsonPrimitive.content to it.jsonObject["value"]!!.jsonPrimitive.content
                        }.orEmpty(),
                )
                files.clear()
                files.putAll(staged)
                commits++
            }

            override fun abort() {
                aborts++
            }
        }
    }

    /** Everything stored, comparable: the exported database and the files' content. */
    fun snapshot(): Pair<JsonObject, Map<String, List<Byte>>> =
        Json.parseToJsonElement(exportDatabase()).jsonObject to files.mapValues { it.value.toList() }
}

/** Builds a zip in memory from (name, bytes) entries, in the given order. */
fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        entries.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

/** Entries of a zip, in order. */
fun unzip(bytes: ByteArray): List<Pair<String, ByteArray>> {
    val result = mutableListOf<Pair<String, ByteArray>>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        generateSequence { zip.nextEntry }.forEach { result += it.name to zip.readBytes() }
    }
    return result
}
